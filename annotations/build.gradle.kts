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
    options.release = 17
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "annotations"
            from(components["java"])
        }
    }
    repositories {
        listOf("releases", "snapshots").forEach { type ->
            maven("https://repo.polyfrost.org/$type") {
                name = "polyfrost${type.replaceFirstChar(Char::uppercase)}"
                credentials {
                    username = providers.gradleProperty("polyfrostRepoUsername").orNull
                    password = providers.gradleProperty("polyfrostRepoToken").orNull
                }
            }
        }
    }
}
