package org.polyfrost.gradle.features.test

import net.fabricmc.loom.task.prod.ClientProductionRunTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Launches Minecraft.")
abstract class OrnitheProductionRunTask : ClientProductionRunTask() {
    @get:Classpath
    abstract val intermediary: ConfigurableFileCollection

    init {
        val loom = extension
        classpath.setFrom(
            project.configurations.named(TEST_CLIENT_LIBRARIES),
            project.provider { loom.minecraftProvider.minecraftClientJar },
            detachedConfigurationProvider(FABRIC_LOADER, projectLoaderVersion),
            intermediary,
        )
    }

    companion object {
        const val TEST_CLIENT_LIBRARIES = "minecraftTestClientRuntimeLibraries"
        const val FABRIC_LOADER = "net.fabricmc:fabric-loader:%s"
    }
}
