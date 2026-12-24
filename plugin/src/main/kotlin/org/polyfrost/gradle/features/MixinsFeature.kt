package org.polyfrost.gradle.features

import dev.kikugie.fletching_table.FTBaseExtension
import dev.kikugie.fletching_table.FTMixinExtension
import java.io.File
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PluginInfo
import org.polyfrost.gradle.PolyfrostExtension

object MixinsFeature : Feature {
    override val name: String = "mixins"

    private const val FLETCHING_TABLE_MIXIN = "dev.kikugie.fletching-table.mixin"
    private const val MIXIN_CONSTRAINTS = "com.moulberry:mixinconstraints"
    private const val MIXIN_CONSTRAINTS_LICENSE = "LICENSE_MixinConstraints"
    private val mixinConfigKeys = Regex(""""(?:minVersion|compatibilityLevel)"\s*:""")

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val bundled = listOf("implementation", if (ctx.isForgeLike) "jarJar" else "include")
        registerMixins(project, ext, bundled)
        for (configuration in bundled) {
            project.configurations.named(configuration) {
                dependencies.addAllLater(
                    project.provider {
                        if (!ext.mixinConstraintsEnabled.get()) return@provider emptyList()
                        listOf(project.dependencies.create("$MIXIN_CONSTRAINTS:${ctx.requireProp("deps.mixinconstraints")}"))
                    },
                )
            }
        }
        bundleLicense(project, ext)
    }

    // MixinConstraints' own jar doesn't contain its license, which has to come with every copy
    private fun bundleLicense(project: Project, ext: PolyfrostExtension) {
        val file = project.layout.buildDirectory.file("generated/polyfrost/$MIXIN_CONSTRAINTS_LICENSE")
        val license = project.tasks.register("generateMixinConstraintsLicense") {
            val text = checkNotNull(PluginInfo::class.java.getResource(MIXIN_CONSTRAINTS_LICENSE)) { "$MIXIN_CONSTRAINTS_LICENSE is missing from the plugin jar" }.readText()
            inputs.property("text", text)
            outputs.file(file)
            doLast { file.get().asFile.writeText(text) }
        }
        val licenses = ext.mixinConstraintsEnabled.map { if (it) listOf(file.get()) else emptyList() }
        project.tasks.named("jar", Jar::class.java) {
            dependsOn(license)
            from(licenses)
        }
    }

    private fun registerMixins(project: Project, ext: PolyfrostExtension, bundled: List<String>) {
        project.pluginManager.apply(FLETCHING_TABLE_MIXIN)
        val fletchingTable = project.extensions.getByType(FTBaseExtension::class.java) as ExtensionAware
        val mixins = fletchingTable.extensions.getByType(FTMixinExtension::class.java)
        mixins.backend.set(FTMixinExtension.MixinBackend.JAVA)
        val configs = configs(project)
        if (configs.isEmpty()) return
        project.tasks.named("jar", Jar::class.java) {
            inputs.property("polyfrostMixinRequirements", "relaxed")
            filteringCharset = "UTF-8"
            filesMatching(configs) { filter(RelaxMixinConfig::class.java) }
        }
        bundled.forEach { project.dependencies.add(it, "${PluginInfo.GROUP}:mixin-plugin:${PluginInfo.version}") }
        val constraints = ext.mixinConstraintsEnabled
        project.tasks.named("processResources", ProcessResources::class.java) {
            inputs.property("polyfrostMixinConstraints", constraints)
            filesMatching(configs) { filter(if (constraints.get()) AddConstraintsPlugin::class.java else AddMixinPlugin::class.java) }
        }
        val main = project.extensions.getByType(SourceSetContainer::class.java).getByName("main")
        val repositories = project.repositories.toList()
        // this runs at apply time because Fletching Table adds its dependencies on the first mixin() call
        mixins.configure(main) { configs.forEach { mixin(it, it) } }
        // Fletching Table adds an unfiltered mavenLocal() and its own snapshot repo; ModRepositories covers both
        project.repositories.removeIf { it !in repositories }
    }

    /**
     * The names of the mixin configs in the mod's resources.
     */
    fun configs(project: Project): List<String> =
        project.rootDir.resolve("src/main/resources").listFiles { file -> isMixinConfig(file) }.orEmpty().map { it.name }.sorted()

    private fun isMixinConfig(file: File): Boolean {
        if (!file.isFile || file.extension != "json") return false
        val text = file.readText(Charsets.UTF_8)
        return "\"package\"" in text && mixinConfigKeys.containsMatchIn(text)
    }
}
