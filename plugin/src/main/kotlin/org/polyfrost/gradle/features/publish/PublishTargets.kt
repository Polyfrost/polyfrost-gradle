package org.polyfrost.gradle.features.publish

import org.polyfrost.gradle.ModLoader

data class PublishTarget(val enabled: Boolean, val projectId: String?, val token: String?)

data class PublishTargets(
    val modrinth: PublishTarget,
    val curseforge: PublishTarget,
    val github: PublishTarget,
    val dryRun: Boolean,
    val reasons: List<String>,
) {
    companion object {
        const val DRY_RUN_PROPERTY = "polyfrost.publish.dryRun"
        const val MODRINTH_TOKEN = "polyfrost.modrinth.token"
        const val CURSEFORGE_TOKEN = "polyfrost.curseforge.token"
        const val GITHUB_TOKEN = "polyfrost.github.token"
        private const val GITHUB = "github"

        val RENAMED_PROPERTIES: Map<String, String> = mapOf(
            "modrinth.token" to MODRINTH_TOKEN,
            "publish.modrinth.token" to MODRINTH_TOKEN,
            "curseforge.token" to CURSEFORGE_TOKEN,
            "publish.curseforge.token" to CURSEFORGE_TOKEN,
            "github.token" to GITHUB_TOKEN,
            "polyfrostRepoUsername" to PolyfrostMaven.USERNAME,
            "polyfrostRepoToken" to PolyfrostMaven.TOKEN,
        )

        fun resolve(
            local: (String) -> String?,
            gradle: (String) -> String?,
            forceDryRun: Boolean,
            originRepository: String? = null,
            propertyKey: (String) -> String = { it },
        ): PublishTargets {
            val reasons = mutableListOf<String>()
            if (forceDryRun) reasons += "-P${propertyKey(DRY_RUN_PROPERTY)}=true is set"
            val modrinth = target("modrinth", MODRINTH_TOKEN, local, gradle, propertyKey, reasons)
            val curseforge = target("curseforge", CURSEFORGE_TOKEN, local, gradle, propertyKey, reasons)
            val github = target(GITHUB, GITHUB_TOKEN, local, gradle, propertyKey, reasons, originRepository)
            return PublishTargets(modrinth, curseforge, github, reasons.isNotEmpty(), reasons)
        }

        private fun target(
            platform: String,
            tokenKey: String,
            local: (String) -> String?,
            gradle: (String) -> String?,
            propertyKey: (String) -> String,
            reasons: MutableList<String>,
            fallback: String? = null,
        ): PublishTarget {
            val key = "publish.$platform"
            val declared = local(key) ?: local("$key.id")
            if (declared != null && declared.isBlank()) return PublishTarget(false, null, null)
            val raw = declared ?: fallback
            val token = gradle(tokenKey)?.takeIf(String::isNotBlank)
            if (raw == null) {
                val origin = if (platform == GITHUB) ", and origin is not a GitHub repository" else ""
                reasons += "$key is not set in stonecutter.properties.toml or gradle.properties$origin"
            }
            if (token == null) reasons += "the Gradle property ${propertyKey(tokenKey)} is not set"
            return PublishTarget(true, raw?.trim(), token)
        }
    }
}

data class PublishSlugs(val requires: List<String>, val optional: List<String>)

object PublishDependencies {
    const val ONECONFIG = "oneconfig"
    const val FABRIC_API = "fabric-api"
    const val OSL = "osl"
    const val KOTLIN_FOR_FORGE = "kotlin-for-forge"
    const val FABRIC_LANGUAGE_KOTLIN = "fabric-language-kotlin"

    val fabricOnly: Set<String> = setOf(FABRIC_API, OSL, FABRIC_LANGUAGE_KOTLIN, "modmenu", "fabric")

    fun modrinth(
        loader: ModLoader,
        oneconfig: Boolean,
        fabricApi: Boolean,
        composeBundle: String?,
        requires: List<String>,
        optional: List<String>,
        kotlin: Boolean = false,
    ): PublishSlugs {
        val automatic = buildList {
            if (oneconfig) add(ONECONFIG)
            when {
                loader.isForgeLike -> if (kotlin) add(KOTLIN_FOR_FORGE)
                loader == ModLoader.ORNITHE -> add(OSL)
                fabricApi -> add(FABRIC_API)
            }
            if (kotlin && !loader.isForgeLike) add(FABRIC_LANGUAGE_KOTLIN)
        }
        return slugs(loader, automatic, requires, composeBundle, optional)
    }

    fun curseforge(
        loader: ModLoader,
        oneconfig: Boolean,
        fabricApi: Boolean,
        composeBundle: String?,
        requires: List<String>,
        optional: List<String>,
        kotlin: Boolean = false,
    ): PublishSlugs {
        val automatic = buildList {
            if (oneconfig) add(ONECONFIG)
            when {
                loader.isForgeLike -> if (kotlin) add(KOTLIN_FOR_FORGE)
                fabricApi -> add(FABRIC_API)
            }
            if (kotlin && !loader.isForgeLike) add(FABRIC_LANGUAGE_KOTLIN)
        }
        return slugs(loader, automatic, requires, composeBundle, optional)
    }

    private fun slugs(
        loader: ModLoader,
        automatic: List<String>,
        requires: List<String>,
        composeBundle: String?,
        optional: List<String>,
    ): PublishSlugs {
        val allowed: (String) -> Boolean = { !loader.isForgeLike || it !in fabricOnly }
        val required = (automatic + requires + listOfNotNull(composeBundle?.takeIf(String::isNotBlank)))
            .map(String::trim)
            .filter { it.isNotEmpty() && allowed(it) }
            .distinct()
        val optionalOnly = optional.map(String::trim).filter { it.isNotEmpty() && it !in required && allowed(it) }.distinct()
        return PublishSlugs(required, optionalOnly)
    }
}
