package org.polyfrost.gradle

import java.util.Properties

object PluginInfo {
    const val GROUP = "org.polyfrost.gradle"

    private val properties: Properties by lazy {
        Properties().apply {
            PluginInfo::class.java.getResourceAsStream("plugin.properties")?.use(::load)
                ?: error("The polyfrost-gradle jar is missing plugin.properties. Rebuild or reinstall the plugin.")
        }
    }

    val version: String get() = properties.getProperty("version")
    val loomVersion: String get() = properties.getProperty("loomVersion")
    val kotlinVersion: String get() = properties.getProperty("kotlinVersion")
}
