package org.polyfrost.gradle.features

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.io.FilterReader
import java.io.Reader
import java.io.StringReader

/**
 * Names the shared mixin plugin (`mixin-plugin/` in this repo) in the mixin configs that don't name one of their own.
 */
object SharedMixinPlugin {
    private const val PLUGIN = "plugin"
    private const val DEFAULT = "org.polyfrost.mixin.PolyfrostMixinPlugin"
    private const val WITH_CONSTRAINTS = "org.polyfrost.mixin.PolyfrostConstraintsPlugin"
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun addTo(config: String, constraints: Boolean): String {
        val root = JsonParser.parseString(config).asJsonObject
        if (root.has(PLUGIN)) return config
        root.addProperty(PLUGIN, if (constraints) WITH_CONSTRAINTS else DEFAULT)
        return gson.toJson(root) + "\n"
    }
}

class AddMixinPlugin(config: Reader) : FilterReader(StringReader(SharedMixinPlugin.addTo(config.readText(), constraints = false)))

class AddConstraintsPlugin(config: Reader) : FilterReader(StringReader(SharedMixinPlugin.addTo(config.readText(), constraints = true)))
