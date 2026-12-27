package org.polyfrost.gradle.quality

import java.io.File
import java.util.Timer
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import javax.tools.ToolProvider
import kotlin.concurrent.fixedRateTimer
import kotlin.concurrent.thread
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.LineNumberNode
import org.polyfrost.gradle.features.quality.CodeChecks
import org.polyfrost.gradle.features.quality.CodeSource
import org.polyfrost.gradle.features.quality.GameClasses
import org.polyfrost.gradle.features.quality.GraphicsCalls
import org.polyfrost.gradle.features.quality.InputConstantChecks
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.ThreadChecks

class CodeChecksTest {
    @TempDir
    lateinit var dir: File

    private val game = mapOf(
        "org/lwjgl/opengl/GL11C.java" to """
            package org.lwjgl.opengl;
            public class GL11C {
                public static void glEnable(int cap) {}
                public static void glBindTexture(int target, int texture) {}
                public static void nglReadPixels(int x) {}
                public static void glReadPixels(int x) {}
                public static void glFinish() {}
            }
        """,
        "org/lwjgl/vulkan/VK10.java" to """
            package org.lwjgl.vulkan;
            public class VK10 {
                public static void vkCmdDraw() {}
                public static void vkCmdPipelineBarrier() {}
                public static void vkCmdDispatch() {}
            }
        """,
        "org/lwjgl/glfw/GLFW.java" to """
            package org.lwjgl.glfw;
            public class GLFW {
                public static final int GLFW_PRESS = 1, GLFW_KEY_LEFT_SHIFT = 340, GLFW_KEY_MENU = 348, GLFW_TRUE = 1, GLFW_HAND_CURSOR = 340;
            }
        """,
        "com/mojang/blaze3d/platform/InputConstants.java" to """
            package com.mojang.blaze3d.platform;
            public class InputConstants {
                public static final int PRESS = 1, KEY_LSHIFT = 340;
                private static final int KEY_MENU = 348;
            }
        """,
        "com/mojang/blaze3d/platform/GlStateManager.java" to """
            package com.mojang.blaze3d.platform;
            import org.lwjgl.opengl.GL11C;
            public class GlStateManager {
                static class BooleanState {
                    static final int BLEND = Integer.valueOf(3042);
                    void enable(int cap) { GL11C.glEnable(cap); }
                }
                public static void _bindTexture(int texture) { GL11C.glBindTexture(3553, texture); }
            }
        """,
        "com/mojang/blaze3d/platform/Backend.java" to """
            package com.mojang.blaze3d.platform;
            public class Backend {
                void draw() { org.lwjgl.vulkan.VK10.vkCmdDraw(); org.lwjgl.vulkan.VK10.vkCmdPipelineBarrier(); org.lwjgl.opengl.GL11C.glReadPixels(0); }
            }
        """,
        "org/spongepowered/asm/mixin/Mixin.java" to """
            package org.spongepowered.asm.mixin;
            public @interface Mixin { Class<?>[] value() default {}; String[] targets() default {}; }
        """,
    )

    private fun compile(sources: Map<String, String>): List<ClassNode> {
        val src = dir.resolve("src")
        val files = sources.map { (path, text) -> src.resolve(path).apply { parentFile.mkdirs() }.also { it.writeText(text.trimIndent()) } }
        val out = dir.resolve("out")
        val result = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-g", "-d", out.path, "-proc:none", *files.map { it.path }.toTypedArray())
        check(result == 0) { "the test code does not compile" }
        return out.walkTopDown().filter { it.extension == "class" }.map { read(it.readBytes()) }.toList()
    }

    private fun read(bytes: ByteArray) = ClassNode().also { ClassReader(bytes).accept(it, 0) }

    private fun run(source: String): List<String> {
        val all = compile(game + ("mod/Test.java" to source)).partition { it.name.startsWith("mod/") }
        val gameClasses = GameClasses(
            all.second.filter { GraphicsCalls.isRenderer(it.name) && !it.name.endsWith("InputConstants") },
            all.second.filter { it.name in InputConstantChecks.sources + InputConstantChecks.INPUT_CONSTANTS }.associateBy { it.name },
        )
        return CodeChecks.run(all.first, listOf(CodeSource("src/main/java/mod/Test.java", source.trimIndent(), SourceLanguage.JAVA)), gameClasses)
            .map { "${it.path.substringAfterLast('/')}:${it.line} ${it.rule} ${it.fix}" }
    }

    @Test
    fun `raw calls fail when Minecraft's renderer makes them too`() {
        val found = run(
            """
            package mod;
            import org.lwjgl.opengl.GL11C;
            import org.lwjgl.vulkan.VK10;
            class Test {
                void test(int cap) {
                    GL11C.glBindTexture(3553, 1);
                    GL11C.nglReadPixels(1);
                    VK10.vkCmdDraw();
                    GL11C.glFinish();
                    VK10.vkCmdDispatch();
                    VK10.vkCmdPipelineBarrier();
                    GL11C.glEnable(3042);
                    GL11C.glEnable(2848);
                    GL11C.glEnable(cap);
                }
            }
            """,
        )
        assertEquals(
            listOf(
                "Test.java:6 RawGraphicsCall Use GlStateManager._bindTexture.",
                "Test.java:7 RawGraphicsCall Use Backend.",
                "Test.java:8 RawGraphicsCall Use Backend.",
                "Test.java:12 RawGraphicsCall Use GlStateManager.",
            ),
            found,
        )
    }

    @Test
    fun `mixins into Minecraft's renderer may make raw calls`() {
        fun mixin(target: String) = run(
            """
            package mod;
            import org.lwjgl.opengl.GL11C;
            @org.spongepowered.asm.mixin.Mixin(targets = "$target")
            class Test {
                void test() { GL11C.glBindTexture(3553, 1); }
            }
            """,
        )
        assertEquals(emptyList<String>(), mixin("com.mojang.blaze3d.platform.Backend"))
        assertEquals(listOf("Test.java:5 RawGraphicsCall Use GlStateManager._bindTexture."), mixin("net.minecraft.client.Minecraft"))
    }

    @Test
    fun `input constants fail when InputConstants has one of the same kind and value`() {
        val found = run(
            """
            package mod;
            import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
            import org.lwjgl.glfw.GLFW;
            class Test {
                // GLFW_PRESS
                int[] all = {GLFW_PRESS, GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_MENU, GLFW.GLFW_TRUE, GLFW.GLFW_HAND_CURSOR};
            }
            """,
        )
        assertEquals(
            listOf("Test.java:6 RawInputConstant Use InputConstants.PRESS.", "Test.java:6 RawInputConstant Use InputConstants.KEY_LSHIFT."),
            found,
        )
    }

    @Test
    fun `threads have to be daemons`() {
        val found = run(
            """
            package mod;
            import java.util.Timer;
            import java.util.concurrent.Executors;
            import java.util.concurrent.ThreadFactory;
            class Test {
                Thread field = new Thread(() -> {});
                static class Own extends Thread {}
                static class OwnDaemon extends Thread { OwnDaemon() { setDaemon(true); } }

                void bad(Runnable task) throws Exception {
                    new Thread(task).start();
                    Thread off = new Thread(task);
                    off.setDaemon(false);
                    new Own().start();
                    Executors.newCachedThreadPool();
                    Executors.newFixedThreadPool(2, Executors.defaultThreadFactory());
                    new Timer("name");
                    new Timer(false);
                    com.sun.net.httpserver.HttpServer.create().start();
                }

                void good(Runnable task) throws Exception {
                    field.setDaemon(true);
                    Thread first = new Thread(task);
                    Thread second = new Thread(task);
                    second.setDaemon(true);
                    first.setDaemon(true);
                    new OwnDaemon().start();
                    Runtime.getRuntime().addShutdownHook(new Thread(task));
                    ThreadFactory daemons = run -> {
                        Thread thread = Executors.defaultThreadFactory().newThread(run);
                        thread.setDaemon(true);
                        return thread;
                    };
                    Executors.newCachedThreadPool(daemons);
                    Executors.newWorkStealingPool();
                    new Timer("name", true);
                    Thread starter = new Thread(() -> server().start());
                    starter.setDaemon(true);
                }

                static com.sun.net.httpserver.HttpServer server() { return null; }
            }
            """,
        )
        assertEquals(listOf(11, 12, 14, 15, 16, 17, 18, 19).map { "Test.java:$it NonDaemonThread" }, found.map { it.substringBeforeLast(" NonDaemonThread") + " NonDaemonThread" })
    }

    @Test
    fun `kotlin threads have to be daemons`() {
        val type = requireNotNull(KotlinThreads::class.java.getResourceAsStream("CodeChecksTest\$KotlinThreads.class")).use { read(it.readBytes()) }
        val first = type.methods.single { it.name == "bad" }.instructions.firstNotNullOf { (it as? LineNumberNode)?.line }
        val lines = File("src/test/kotlin/org/polyfrost/gradle/quality/CodeChecksTest.kt").readLines().size
        assertEquals((0..5).map { first + it }, ThreadChecks.find(type, ThreadChecks.plainThreads(listOf(type)), lines).map { it.line }.sorted())
    }

    @Test
    fun `a suppression covers its declaration`() {
        val found = run(
            """
            package mod;
            class Test {
                @SuppressWarnings("NonDaemonThread")
                void suppressed() {
                    new Thread(() -> {}).start();
                }

                @SuppressWarnings("unchecked")
                void other() {
                    new Thread(() -> {}).start();
                }
            }
            """,
        )
        assertEquals(listOf("Test.java:10 NonDaemonThread Set isDaemon = true before the thread starts."), found)
    }

    @Suppress("unused") // only its compiled code is read
    private class KotlinThreads {
        private val field = Thread {}.apply { isDaemon = true }

        fun bad() {
            thread { }
            thread(isDaemon = false) { }
            Thread { }.apply { name = "name" }.start()
            Thread.ofPlatform().name("name").start { }
            fixedRateTimer("name", period = 1000L) { }
            ThreadPoolExecutor(1, 1, 0L, TimeUnit.SECONDS, LinkedBlockingQueue())
        }

        fun good() {
            thread(isDaemon = true) { }
            thread(start = false) { }.apply { isDaemon = true }.start()
            Thread { }.also { it.isDaemon = true }.start()
            Thread.ofPlatform().daemon().name("name").start { }
            Thread.ofVirtual().start { }
            fixedRateTimer("name", daemon = true, period = 1000L) { }
            Executors.newSingleThreadExecutor { task -> Thread(task, "name").apply { isDaemon = true } }
            Timer("name", true)
        }
    }
}
