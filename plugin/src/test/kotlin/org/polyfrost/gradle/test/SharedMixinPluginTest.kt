package org.polyfrost.gradle.test

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.SharedMixinPlugin

class SharedMixinPluginTest {
    private val config = """{"package": "org.polyfrost.test.mixin", "compatibilityLevel": "${'$'}{java}", "mixins": ["A"]}"""

    private fun json(text: String) = JsonParser.parseString(text)

    @Test
    fun `a config without a plugin gets the shared one and keeps the rest`() {
        assertEquals(json(config.dropLast(1) + """, "plugin": "org.polyfrost.mixin.PolyfrostMixinPlugin"}"""), json(SharedMixinPlugin.addTo(config, constraints = false)))
    }

    @Test
    fun `mixinConstraints picks the plugin that follows its annotations`() {
        assertEquals(json(config.dropLast(1) + """, "plugin": "org.polyfrost.mixin.PolyfrostConstraintsPlugin"}"""), json(SharedMixinPlugin.addTo(config, constraints = true)))
    }

    @Test
    fun `a mod's own plugin stays`() {
        val own = config.dropLast(1) + """, "plugin": "org.polyfrost.test.MixinPlugin"}"""
        assertEquals(own, SharedMixinPlugin.addTo(own, constraints = true))
    }
}
