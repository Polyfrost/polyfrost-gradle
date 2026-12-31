package org.polyfrost.gradle.test

import java.io.File
import java.util.zip.ZipFile
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.QualityFeature

@EnabledIfEnvironmentVariable(named = MixinTestFunctionalTest.ENV, matches = ".+")
class MixinTestFunctionalTest {
    @TempDir
    lateinit var dir: File

    private val node: String = System.getenv(NODE_ENV)?.takeIf(String::isNotBlank) ?: "1.21.11"

    private fun copyMod(): String {
        val source = File(System.getenv(ENV))
        source.walkTopDown()
            .onEnter { it == source || it.name !in skipped }
            .filter(File::isFile)
            .forEach { it.copyTo(dir.resolve(it.relativeTo(source)), overwrite = true) }
        val settings = dir.resolve("settings.gradle.kts")
        settings.writeText(settings.readText().replace(Regex("""(id\("org\.polyfrost\.mod\.settings"\))\s+version\s+"[^"]*""""), "$1"))
        dir.resolve("gradle.properties").appendText("\norg.gradle.jvmargs=-Xmx4g\n")
        dir.resolve("src/test/kotlin").deleteRecursively()
        dir.resolve("src/test/java").deleteRecursively()
        return Regex("""mod\.id\s*=\s*"([^"]+)"""").find(dir.resolve("stonecutter.properties.toml").readText())!!.groupValues[1]
    }

    private fun breakMixins(modId: String) {
        dir.resolve("src/main/java/org/polyfrost/gradletest/mixin/BrokenMixin.java").apply {
            parentFile.mkdirs()
            writeText(
                """
                package org.polyfrost.gradletest.mixin;

                import net.minecraft.client.Minecraft;
                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.injection.At;
                import org.spongepowered.asm.mixin.injection.Inject;
                import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

                @Mixin(Minecraft.class)
                public abstract class BrokenMixin {
                    @Inject(method = "polyfrost${'$'}doesNotExist", at = @At("HEAD"))
                    private void $modId${'$'}neverRuns(CallbackInfo ci) {
                    }
                }
                """.trimIndent() + "\n",
            )
        }
        dir.resolve("src/main/resources/mixins.polyfrostbroken.json").writeText(
            """
            {
              "required": true,
              "minVersion": "0.8",
              "package": "org.polyfrost.gradletest.mixin",
              "compatibilityLevel": "JAVA_21",
              "client": ["BrokenMixin"],
              "injectors": { "defaultRequire": 1 }
            }
            """.trimIndent() + "\n",
        )
        val modJson = dir.resolve("src/main/resources/fabric.mod.json")
        modJson.writeText(modJson.readText().replaceFirst(Regex("\"mixins\"\\s*:\\s*\\["), "\"mixins\": [\"mixins.polyfrostbroken.json\", "))
    }

    private fun runner() = GradleRunner.create()
        .withProjectDir(dir)
        .withPluginClasspath()
        .withArguments(":$node:test", "-P${QualityFeature.WARN_ONLY_PROPERTY}=true", "--console=plain", "--configuration-cache", "--stacktrace")

    @Test
    fun `the generated mixin test passes on a working mod`() {
        copyMod()
        runner().build()
        assertTrue(dir.resolve("versions/$node/build/generated/polyfrost/mixinTest/java/org/polyfrost/gradle/test/MixinTest.java").isFile)
        assertTrue(!dir.resolve("versions/$node/logs").exists(), "the game test wrote logs outside build/")
    }

    @Test
    fun `a clean keeps the configuration cache entry reusable`() {
        copyMod()
        val args = listOf("-P${QualityFeature.WARN_ONLY_PROPERTY}=true", "--console=plain", "--configuration-cache")
        val runner = GradleRunner.create().withProjectDir(dir).withPluginClasspath()
        // Loom writes its mapped Minecraft jar during the first run, which invalidates that entry once
        repeat(2) { runner.withArguments(listOf(":$node:processResources") + args).build() }
        runner.withArguments(listOf(":$node:clean") + args).build()
        val output = runner.withArguments(listOf(":$node:processResources") + args).build().output
        assertTrue("Reusing configuration cache" in output, output)
    }

    @Test
    fun `the tests do not wait for the mod jar`() {
        copyMod()
        val output = GradleRunner.create().withProjectDir(dir).withPluginClasspath()
            .withArguments(":$node:test", "-m", "--console=plain", "--configuration-cache").build().output
        assertTrue(":$node:compileTestKotlin SKIPPED" in output, output)
        assertTrue(":$node:jar SKIPPED" !in output, output)
    }

    @Test
    fun `the generated mixin test fails on a mixin whose target method does not exist`() {
        breakMixins(copyMod())
        val output = runner().buildAndFail().output
        assertTrue("MixinTest" in output && "mixinsLoadSuccessfully" in output, output)
        assertTrue("polyfrost\$doesNotExist" in output, output)
    }

    @Test
    fun `the jar contains the license of the bundled MixinConstraints`() {
        copyMod()
        dir.resolve("build.gradle.kts").appendText("\npolyfrost { mixinConstraints() }\n")
        GradleRunner.create().withProjectDir(dir).withPluginClasspath()
            .withArguments(":$node:assemble", "-P${QualityFeature.WARN_ONLY_PROPERTY}=true", "--console=plain", "--configuration-cache").build()
        val jar = dir.resolve("versions/$node/build/libs").listFiles().orEmpty().single { it.extension == "jar" && !it.name.endsWith("-sources.jar") }
        val license = ZipFile(jar).use { zip -> zip.getEntry("LICENSE_MixinConstraints")?.let { zip.getInputStream(it).reader().readText() } }
        assertTrue(license.orEmpty().contains("Copyright (c) 2023 Moulberry"), jar.name)
    }

    @Test
    fun `mixinTest false removes the generated test`() {
        copyMod()
        dir.resolve("build.gradle.kts").appendText("\npolyfrost { tests { mixinTest.set(false) } }\n")
        runner().build()
        assertTrue(!dir.resolve("versions/$node/build/generated/polyfrost/mixinTest/java/org/polyfrost/gradle/test/MixinTest.java").exists())
    }

    companion object {
        const val ENV = "POLYFROST_TEST_MOD"
        const val NODE_ENV = "POLYFROST_TEST_NODE"
        private val skipped = setOf("build", ".gradle", ".kotlin", "run", ".git")
    }
}
