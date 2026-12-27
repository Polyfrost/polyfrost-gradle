package org.polyfrost.gradle.features.quality

import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.analysis.Analyzer
import org.objectweb.asm.tree.analysis.Frame
import org.objectweb.asm.tree.analysis.SourceInterpreter
import org.objectweb.asm.tree.analysis.SourceValue

/**
 * Finds threads that are not daemons, including the ones that executors, timers, and servers start on their own.
 */
object ThreadChecks {
    private const val THREAD = "java/lang/Thread"
    private const val THREAD_FACTORY = "Ljava/util/concurrent/ThreadFactory;"
    private const val EXECUTOR = "Ljava/util/concurrent/Executor;"
    private const val KOTLIN_THREADS = "kotlin/concurrent/ThreadsKt"
    private const val KOTLIN_TIMERS = "kotlin/concurrent/TimersKt"
    private const val IS_DAEMON_DEFAULT = 1 shl 1
    private const val SET_DAEMON = "Set isDaemon = true before the thread starts."
    private const val PASS_FACTORY = "Pass a ThreadFactory that sets isDaemon = true on its threads."
    private const val PASS_TRUE = "Pass true for isDaemon."

    private val builders = setOf("com/google/common/util/concurrent/ThreadFactoryBuilder", "org/apache/commons/lang3/concurrent/BasicThreadFactory\$Builder")
    private val factories = setOf("java/lang/Thread.ofPlatform", "java/util/concurrent/Executors.defaultThreadFactory")
    private val pools = setOf(
        "java/util/concurrent/Executors.newCachedThreadPool",
        "java/util/concurrent/Executors.newFixedThreadPool",
        "java/util/concurrent/Executors.newScheduledThreadPool",
        "java/util/concurrent/Executors.newSingleThreadExecutor",
        "java/util/concurrent/Executors.newSingleThreadScheduledExecutor",
        "java/util/concurrent/ThreadPoolExecutor.<init>",
        "java/util/concurrent/ScheduledThreadPoolExecutor.<init>",
    )
    private val nettyGroup = Regex("""io/netty/.*(?:EventLoopGroup|EventExecutorGroup|HashedWheelTimer)\.<init>""")
    private val timers = setOf("java/util/Timer.<init>", "$KOTLIN_TIMERS.timer", "io/netty/util/concurrent/DefaultThreadFactory.<init>")
    private val servers = setOf("com/sun/net/httpserver/HttpServer.start", "com/sun/net/httpserver/HttpsServer.start")

    /**
     * Returns the names of the thread classes in [types] whose constructors leave it to the caller to make them daemons.
     */
    fun plainThreads(types: Iterable<ClassNode>): Set<String> = types.filter { type ->
        type.superName == THREAD && type.methods.none { method ->
            method.name == "<init>" && method.instructions.any { it is MethodInsnNode && it.name == "setDaemon" && it.previous.intConstant() != 0 }
        }
    }.map { it.name }.toSet() + THREAD

    fun find(type: ClassNode, plainThreads: Set<String>, lines: Int): List<CodeFinding> = Scan(type, plainThreads, lines).run()

    private class Creation(val line: Int, val fix: String)

    private class Scan(private val type: ClassNode, private val plainThreads: Set<String>, private val lines: Int) {
        private val created = linkedMapOf<AbstractInsnNode, Creation>()
        private val daemons = hashSetOf<AbstractInsnNode>()
        private val stored = hashMapOf<String, MutableSet<AbstractInsnNode>>()
        private val daemonFields = hashSetOf<String>()
        private val bodies = hashMapOf<AbstractInsnNode, MutableSet<String>>()
        private val serverStarts = mutableListOf<Pair<MethodNode, Int>>()
        private val findings = mutableListOf<CodeFinding>()

        fun run(): List<CodeFinding> {
            for (method in type.methods) {
                if (method.instructions.any(::relevant)) scan(method)
            }
            daemonFields.forEach { daemons += stored[it].orEmpty() }
            val daemonBodies = daemons.flatMap { bodies[it].orEmpty() }.toSet()
            created.filterKeys { it !in daemons }.values.forEach { add(it.line, "A thread created here is not a daemon", it.fix) }
            serverStarts.filter { (method, _) -> method.name + method.desc !in daemonBodies }.forEach { (_, line) ->
                add(line, "The server's own thread is a daemon only if start() is called on one", "Call start() on a daemon thread, such as thread(isDaemon = true) { server.start() }.join().")
            }
            return findings
        }

        private fun relevant(insn: AbstractInsnNode): Boolean = when (insn) {
            is TypeInsnNode -> insn.opcode == Opcodes.NEW && (insn.desc in plainThreads || insn.desc in builders)
            is MethodInsnNode -> insn.key in factories || insn.key in pools || insn.key in timers || insn.key in servers ||
                insn.owner == KOTLIN_THREADS || insn.name == "setDaemon" || nettyGroup.matches(insn.key)
            else -> false
        }

        private fun scan(method: MethodNode) {
            val frames = Analyzer(Origins).analyze(type.name, method)
            var sourceLine = 0
            method.forEachWithLine { index, insn, line ->
                // code of inline functions has lines after the end of the file
                if (line <= lines) sourceLine = line
                val frame = frames[index] ?: return@forEachWithLine
                val inlined = line > lines
                when (insn) {
                    is TypeInsnNode -> if (insn.opcode == Opcodes.NEW && !inlined) {
                        if (insn.desc in plainThreads) created[insn] = Creation(line, SET_DAEMON)
                        if (insn.desc in builders) created[insn] = Creation(line, "Call setDaemon(true) or daemon(true) on the builder.")
                    }
                    is FieldInsnNode -> if (insn.opcode == Opcodes.PUTFIELD || insn.opcode == Opcodes.PUTSTATIC) {
                        stored.getOrPut(insn.name, ::hashSetOf) += frame.getStack(frame.stackSize - 1).insns
                    }
                    is MethodInsnNode -> if (!inlined || insn.owner == KOTLIN_TIMERS) call(method, insn, frame, sourceLine)
                }
            }
        }

        private fun call(method: MethodNode, insn: MethodInsnNode, frame: Frame<SourceValue>, line: Int) {
            val types = Type.getArgumentTypes(insn.desc)
            val first = frame.stackSize - types.size
            fun argument(index: Int): SourceValue = frame.getStack(first + index)
            fun constant(index: Int): Int? = argument(index).insns.singleOrNull()?.intConstant()
            val receiver = if (insn.opcode == Opcodes.INVOKESTATIC) emptySet() else frame.getStack(first - 1).insns

            val lambdas = types.indices.flatMap { argument(it).insns }.filterIsInstance<InvokeDynamicInsnNode>().flatMap { indy ->
                indy.bsmArgs.filterIsInstance<Handle>().filter { it.owner == type.name }.map { it.name + it.desc }
            }
            if (lambdas.isNotEmpty()) (receiver + insn).forEach { bodies.getOrPut(it, ::hashSetOf) += lambdas }

            when {
                insn.key in factories -> created[insn] = Creation(line, if (insn.owner == THREAD) "Call daemon() on the builder." else SET_DAEMON)
                insn.name == "setDaemon" || insn.name == "daemon" -> if (types.isEmpty() || constant(0) != 0) markDaemon(receiver)
                insn.key == "java/lang/Runtime.addShutdownHook" -> markDaemon(argument(0).insns)
                insn.owner == KOTLIN_THREADS && insn.name.startsWith("thread") -> {
                    val default = insn.name.endsWith("\$default") && (constant(types.size - 2) ?: 0) and IS_DAEMON_DEFAULT != 0
                    if (default || constant(1) == 0) created[insn] = Creation(line, "Pass isDaemon = true to thread().")
                }
                insn.key in pools || nettyGroup.matches(insn.key) -> if (THREAD_FACTORY !in insn.desc && EXECUTOR !in insn.desc) {
                    add(line, "${insn.label} starts threads that are not daemons", PASS_FACTORY)
                }
                insn.key in timers -> {
                    val flag = types.indexOf(Type.BOOLEAN_TYPE)
                    if (flag < 0 || constant(flag) == 0) add(line, "${insn.label} starts a thread that is not a daemon", PASS_TRUE)
                }
                insn.key in servers -> serverStarts += method to line
            }
        }

        private fun markDaemon(origins: Set<AbstractInsnNode>) {
            daemons += origins
            daemonFields += origins.filterIsInstance<FieldInsnNode>().map { it.name }
        }

        private fun add(line: Int, problem: String, fix: String) {
            findings += CodeFinding(QualityRules.NON_DAEMON_THREAD, line, "$problem, so it can keep the game's process running after the game closes.", fix)
        }

        private val MethodInsnNode.key get() = "$owner.$name"
        private val MethodInsnNode.label get() = owner.substringAfterLast('/') + if (name == "<init>") "" else ".$name"
    }

    /**
     * Follows a value back to the instruction that created it, through variables, casts, and builder calls.
     */
    private object Origins : SourceInterpreter(Opcodes.ASM9) {
        override fun copyOperation(insn: AbstractInsnNode, value: SourceValue): SourceValue = value

        override fun unaryOperation(insn: AbstractInsnNode, value: SourceValue): SourceValue =
            if (insn.opcode == Opcodes.CHECKCAST) value else super.unaryOperation(insn, value)

        override fun naryOperation(insn: AbstractInsnNode, values: MutableList<out SourceValue>): SourceValue {
            val fluent = insn is MethodInsnNode && insn.opcode != Opcodes.INVOKESTATIC &&
                (insn.owner.startsWith("java/lang/Thread\$Builder") || insn.owner in builders || insn.name == "newThread")
            return if (fluent) values.first() else super.naryOperation(insn, values)
        }
    }
}
