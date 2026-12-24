dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://maven.fabricmc.net/") { name = "FabricMC" } }
            filter { includeGroup("net.fabricmc") }
        }
        mavenCentral()
    }
}

rootProject.name = "mixin-plugin"
