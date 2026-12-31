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
        private val DISABLED = PublishTarget(false, null, null)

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
            propertyKey: (String) -> String = { it },
            githubCli: () -> String? = { null },
        ): PublishTargets {
            val reasons = mutableListOf<String>()
            val missingTokens = mutableListOf<String>()
            if (forceDryRun) reasons += "-P${propertyKey(DRY_RUN_PROPERTY)}=true is set"
            val modrinth = target("modrinth", MODRINTH_TOKEN, local, gradle, propertyKey, reasons, missingTokens)
            val curseforge = target("curseforge", CURSEFORGE_TOKEN, local, gradle, propertyKey, reasons, missingTokens)
            val others = listOf(modrinth, curseforge).filter { it.enabled }
            var github = if (local("publish.github") == null) {
                DISABLED
            } else {
                target("github", GITHUB_TOKEN, local, gradle, propertyKey, reasons, missingTokens)
            }
            // many people have gh logged in, so its login alone doesn't turn the dry run of a build without tokens into a release
            if (github.enabled && github.token == null && reasons.isEmpty() && (others.isEmpty() || others.any { it.token != null })) {
                github = github.copy(token = githubCli())
            }
            // a platform without a token is skipped, unless that leaves nothing to upload
            val nothingToUpload = missingTokens.isNotEmpty() && (others + github).none { it.token != null }
            if (reasons.isNotEmpty() || nothingToUpload) reasons += missingTokens
            return PublishTargets(modrinth, curseforge, github, reasons.isNotEmpty(), reasons)
        }

        private fun target(
            platform: String,
            tokenKey: String,
            local: (String) -> String?,
            gradle: (String) -> String?,
            propertyKey: (String) -> String,
            reasons: MutableList<String>,
            missingTokens: MutableList<String>,
        ): PublishTarget {
            val key = "publish.$platform"
            val declared = local(key) ?: local("$key.id")
            if (declared != null && declared.isBlank()) return DISABLED
            val token = gradle(tokenKey)?.takeIf(String::isNotBlank)
            if (declared == null) reasons += "$key is not set in stonecutter.properties.toml or gradle.properties"
            if (token == null) missingTokens += "the Gradle property ${propertyKey(tokenKey)} is not set"
            return PublishTarget(true, declared?.trim(), token)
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

    // OSL is only on Modrinth, and so are Ornithe jars
    fun slugs(
        loader: ModLoader,
        oneconfig: Boolean,
        fabricApi: Boolean,
        osl: Boolean,
        composeBundle: String?,
        requires: List<String>,
        optional: List<String>,
        kotlin: Boolean = false,
    ): PublishSlugs {
        val automatic = buildList {
            if (oneconfig) add(ONECONFIG)
            when {
                loader.isForgeLike -> if (kotlin) add(KOTLIN_FOR_FORGE)
                loader == ModLoader.ORNITHE -> if (osl) add(OSL)
                fabricApi -> add(FABRIC_API)
            }
            if (kotlin && !loader.isForgeLike) add(FABRIC_LANGUAGE_KOTLIN)
        }
        val allowed: (String) -> Boolean = { !loader.isForgeLike || it !in fabricOnly }
        val required = (automatic + requires + listOfNotNull(composeBundle?.takeIf(String::isNotBlank)))
            .map(String::trim)
            .filter { it.isNotEmpty() && allowed(it) }
            .distinct()
        val optionalOnly = optional.map(String::trim).filter { it.isNotEmpty() && it !in required && allowed(it) }.distinct()
        return PublishSlugs(required, optionalOnly)
    }
}
