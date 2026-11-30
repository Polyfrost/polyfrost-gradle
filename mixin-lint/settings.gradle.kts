pluginManagement {
    repositories {
        gradlePluginPortal()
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
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentral" }
    }
}

rootProject.name = "mixin-lint"
