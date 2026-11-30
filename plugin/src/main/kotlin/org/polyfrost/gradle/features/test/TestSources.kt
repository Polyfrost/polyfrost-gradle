package org.polyfrost.gradle.features.test

object TestSources {
    const val PACKAGE = "org.polyfrost.gradle.test"
    const val SMOKE_PACKAGE = "org.polyfrost.gradle.smoke"
    const val SMOKE_ENTRYPOINT = "$SMOKE_PACKAGE.PolyfrostSmoke"
    const val SMOKE_MOD_ID = "polyfrost-smoke"
    const val SMOKE_SUCCESS = "[polyfrost-smoke] Minecraft started and every mixin applied."
    const val FORGE_MODS_TOML = "META-INF/mods.toml"
    const val PACK_MCMETA = "pack.mcmeta"
    const val LOG4J_CONFIG = "log4j2.xml"
    const val MOD_JSON = "fabric.mod.json"

    private const val ROOT = "/org/polyfrost/gradle/test/"
    private val packageDir = PACKAGE.replace('.', '/')
    private val smokeDir = SMOKE_PACKAGE.replace('.', '/')

    fun testJava(platform: TestPlatform): Map<String, String> = linkedMapOf(
        "$packageDir/TestBootstrap.java" to template(platform.bootstrapTemplate),
        "$packageDir/MixinTest.java" to template("MixinTest.java.txt"),
    )

    fun testResources(platform: TestPlatform): Map<String, String> =
        if (platform.log4jStub) mapOf(LOG4J_CONFIG to template(LOG4J_CONFIG)) else emptyMap()

    fun smokeJava(forge: Boolean = false): Map<String, String> =
        mapOf("$smokeDir/PolyfrostSmoke.java" to template(if (forge) "PolyfrostSmokeForge.java.txt" else "PolyfrostSmoke.java.txt"))

    fun smokeResources(forge: Boolean = false): Map<String, String> = if (forge) {
        mapOf(FORGE_MODS_TOML to template("smoke.mods.toml"), PACK_MCMETA to template("smoke.pack.mcmeta"))
    } else {
        mapOf(MOD_JSON to template("smoke.fabric.mod.json"))
    }

    fun template(name: String): String {
        val stream = TestSources::class.java.getResourceAsStream(ROOT + name)
            ?: error("The polyfrost-gradle jar is missing the test template $name. Rebuild or reinstall the plugin.")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }.replace("\r\n", "\n")
    }
}
