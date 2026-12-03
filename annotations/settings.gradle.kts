dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { mavenCentral() }
            filter { includeGroupByRegex(".*") }
        }
    }
}

rootProject.name = "annotations"
