pluginManagement {
    repositories {
        mavenCentral()
        // the plugin portal redirects whatever it doesn't host to Maven Central, past the mirror CI sets up
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter { includeGroupAndSubgroups("org.gradle.toolchains") }
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://maven.fabricmc.net/") { name = "FabricMC" } }
            filter { includeGroup("net.fabricmc") }
        }
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeGroup("org.polyfrost.gradle") }
        }
        mavenCentral()
    }
}

rootProject.name = "mixin-lint"
