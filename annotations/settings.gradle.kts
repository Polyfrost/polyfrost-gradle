dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentral" } }
            filter { includeGroupByRegex(".*") }
        }
    }
}

rootProject.name = "annotations"
