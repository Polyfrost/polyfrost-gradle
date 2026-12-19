package org.polyfrost.gradle

import java.lang.management.ManagementFactory

object DaemonArgs {
    const val RULE = "core.daemon-args"
    const val KOTLIN_DAEMON_PROPERTY = "kotlin.daemon.jvmargs"
    const val DETEKT_WORKER_PROPERTY = "detekt.use.worker.api"
    const val MAVEN_MIRROR_PROPERTY = "org.gradle.mirror.maven.settings"
    private const val DEFAULT_HEAP = "-Xmx4G"

    val gc: List<String> = listOf("-XX:+UseG1GC", "-XX:G1PeriodicGCInterval=60000", "-XX:-G1PeriodicGCInvokesConcurrent")

    val errorProne: List<String> = listOf(
        "--add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
        "--add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED",
        "--add-exports=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED",
        "--add-exports=jdk.compiler/com.sun.tools.javac.model=ALL-UNNAMED",
        "--add-exports=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED",
        "--add-exports=jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED",
        "--add-exports=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED",
        "--add-exports=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED",
        "--add-opens=jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED",
        "--add-opens=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED",
    )

    private val whitespace = Regex("""\s+""")
    private val collectorFlag = Regex("""-XX:[+-]Use\w+GC""")

    fun recommended(heap: String = DEFAULT_HEAP): String = (listOf(heap) + gc + errorProne).joinToString(" ")

    fun kotlinDaemon(configured: String?, gradleArgs: List<String>): List<String> {
        val base = configured?.split(whitespace)?.filter(String::isNotEmpty)
            ?: gradleArgs.filter { it.startsWith("-Xmx") }.ifEmpty { listOf(DEFAULT_HEAP) }
        val keys = gc.map(::key).toSet()
        return base.filterNot { collectorFlag.matches(it) || key(it) in keys } + gc
    }

    fun missing(gradleArgs: List<String>, errorProneReady: Boolean): List<String> {
        val present = gradleArgs.map(::key).toSet()
        val gcMissing = gc.filterNot { key(it) in present || (collectorFlag.matches(it) && gradleArgs.any { arg -> arg == it }) }
        return gcMissing + if (errorProneReady) emptyList() else errorProne
    }

    fun currentArgs(): List<String> = ManagementFactory.getRuntimeMXBean().inputArguments

    fun errorProneReady(): Boolean {
        val compiler = ModuleLayer.boot().findModule("jdk.compiler").orElse(null) ?: return false
        val unnamed = DaemonArgs::class.java.classLoader.unnamedModule
        return errorProne.map { it.substringAfter('/').substringBefore('=') }.all { compiler.isExported(it, unnamed) }
    }

    fun warning(missing: List<String>, detektInDaemon: Boolean, mirrorMissing: Boolean, heap: String): String = buildString {
        append("w: [polyfrost:$RULE] ")
        if (missing.isNotEmpty()) {
            append("The Gradle daemon is missing ${missing.joinToString(" ")}. Without the --add-* flags every Java compile ")
            append("forks a javac that stays alive per node, and without the G1 flags the daemon keeps its whole heap after a build. ")
        }
        if (detektInDaemon) {
            append("Detekt runs inside the daemon, where it keeps its memory and holds jars open, so clean fails on Windows. ")
        }
        if (mirrorMissing) {
            append("Gradle ignores the Maven mirrors in ~/.m2/settings.xml, such as the Maven Central mirror CI sets up. ")
        }
        append("Set this in gradle.properties (~/.gradle/gradle.properties wins over the project's), then run ./gradlew --stop once:")
        if (missing.isNotEmpty()) append("\n  org.gradle.jvmargs=${recommended(heap)}")
        if (detektInDaemon) append("\n  $DETEKT_WORKER_PROPERTY=true")
        if (mirrorMissing) append("\n  $MAVEN_MIRROR_PROPERTY=true")
    }

    private fun key(arg: String): String = when {
        arg.startsWith("-XX:") -> arg.removePrefix("-XX:").trimStart('+', '-').substringBefore('=')
        else -> arg
    }
}
