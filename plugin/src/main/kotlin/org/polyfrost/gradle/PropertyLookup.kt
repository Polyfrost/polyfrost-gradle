package org.polyfrost.gradle

class PropertyLookup(
    scopes: List<String>,
    private val catalog: Catalog,
    private val modToml: Catalog?,
    private val stonecutter: (String) -> String? = { null },
    private val stonecutterList: (String) -> List<String>? = { key -> stonecutter(key)?.let { listOf(it) } },
) {
    private val scopes: Array<String> = scopes.toTypedArray()

    fun local(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        modToml?.scopedString(key, *scopes) ?: stonecutter(key) ?: modToml?.string(key)
    }

    fun find(vararg keys: String): String? =
        local(*keys) ?: keys.firstNotNullOfOrNull { catalog.string(it, *scopes) }

    fun findList(key: String): List<String>? =
        modToml?.scopedList(key, *scopes)
            ?: stonecutterList(key)
            ?: modToml?.list(key)
            ?: catalog.list(key, *scopes)

    companion object {
        fun scopesFor(nodeName: String, mcVersion: String, loader: ModLoader): List<String> =
            listOf(nodeName, mcVersion, loader.id).distinct()
    }
}
