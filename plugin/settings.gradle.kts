pluginManagement {
    repositories {
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter { includeGroupAndSubgroups("org.gradle.kotlin") }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentral" }
    }
}

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://maven.fabricmc.net/") { name = "FabricMC" } }
            filter { includeGroupAndSubgroups("net.fabricmc") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.ornithemc.net/releases") { name = "OrnitheMC" } }
            filter {
                includeGroupAndSubgroups("net.ornithemc")
                includeGroup("io.github.gaming32")
            }
        }
        exclusiveContent {
            forRepository { maven("https://maven.neoforged.net/releases") { name = "NeoForged" } }
            filter { includeGroupAndSubgroups("net.neoforged") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.kikugie.dev/releases") { name = "KikuGie" } }
            filter { includeGroupAndSubgroups("dev.kikugie") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.deftu.dev/snapshots") { name = "DeftuSnapshots" } }
            filter { includeGroup("dev.deftu") }
        }
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter {
                includeGroup("me.modmuss50")
                includeGroup("net.ltgt.gradle")
                includeGroup("org.jetbrains.intellij.plugins")
                includeGroup("org.gradle.toolchains")
                includeGroup("gradle.plugin.org.jetbrains.gradle.plugin.idea-ext")
            }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentral" }
    }
}

rootProject.name = "plugin"
