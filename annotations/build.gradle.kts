plugins {
    `java-library`
    `maven-publish`
}

group = "org.polyfrost.gradle"
version = rootDir.resolve("../VERSION").readText().trim()

java {
    withSourcesJar()
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 8
    options.compilerArgs.addAll(listOf("-Xlint:all,-options", "-Werror"))
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "annotations"
            from(components["java"])
        }
    }
    repositories {
        mapOf(
            "polyfrostReleases" to "https://repo.polyfrost.org/releases",
            "polyfrostSnapshots" to "https://repo.polyfrost.org/snapshots",
        ).forEach { (repoName, repoUrl) ->
            maven(repoUrl) {
                name = repoName
                credentials {
                    username = providers.gradleProperty("polyfrost.maven.username").orNull
                    password = providers.gradleProperty("polyfrost.maven.token").orNull
                }
            }
        }
    }
}
