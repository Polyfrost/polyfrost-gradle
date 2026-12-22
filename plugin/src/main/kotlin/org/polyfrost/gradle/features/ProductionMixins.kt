package org.polyfrost.gradle.features

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.FilterReader
import java.io.Reader
import java.io.StringReader

/**
 * Switches a mixin config between failing the game on a missed injection and carrying on without it. The sources and the
 * dev run are strict. The released jar isn't, so a clash with another mod costs players one feature instead of the game.
 */
object ProductionMixins {
    private const val REQUIRED = "required"
    private const val INJECTORS = "injectors"
    private const val DEFAULT_REQUIRE = "defaultRequire"
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun relax(config: String): String = edit(config, required = false, defaultRequire = 0)

    fun require(config: String): String = edit(config, required = true, defaultRequire = 1)

    // Mixin throws an Error for a missed defaultRequire, which stops the game even when the config isn't required
    private fun edit(config: String, required: Boolean, defaultRequire: Int): String {
        val root = JsonParser.parseString(config).asJsonObject
        root.addProperty(REQUIRED, required)
        val injectors = root.getAsJsonObject(INJECTORS) ?: JsonObject().also { root.add(INJECTORS, it) }
        injectors.addProperty(DEFAULT_REQUIRE, defaultRequire)
        return gson.toJson(root) + "\n"
    }
}

class RelaxMixinConfig(config: Reader) : FilterReader(StringReader(ProductionMixins.relax(config.readText())))

class RequireMixinConfig(config: Reader) : FilterReader(StringReader(ProductionMixins.require(config.readText())))
