pluginManagement {
    repositories {
        mavenCentral()
        // the plugin portal redirects whatever it doesn't host to Maven Central, past the mirror CI sets up
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter { includeGroupAndSubgroups("org.gradle.kotlin") }
        }
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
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
            forRepository { maven("https://repo.polyfrost.org/releases") { name = "PolyfrostReleases" } }
            filter { includeGroup("org.polyfrost") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.kikugie.dev/releases") { name = "KikuGie" } }
            filter { includeGroup("dev.kikugie") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.kikugie.dev/snapshots") { name = "KikuGieSnapshots" } }
            filter { includeGroup("dev.kikugie.fletching-table") }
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
    }
}

rootProject.name = "plugin"
