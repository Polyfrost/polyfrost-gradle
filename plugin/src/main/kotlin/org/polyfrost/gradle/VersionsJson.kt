package org.polyfrost.gradle

import com.google.gson.Gson

object VersionsJson {
    private val gson = Gson()

    fun of(nodes: List<String>): String = gson.toJson(nodes)
}
