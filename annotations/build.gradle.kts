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
        val snapshot = version.toString().endsWith("-SNAPSHOT")
        maven("https://repo.polyfrost.org/${if (snapshot) "snapshots" else "releases"}") {
            name = if (snapshot) "polyfrostSnapshots" else "polyfrostReleases"
            credentials {
                username = providers.gradleProperty("polyfrost.maven.username").orNull
                password = providers.gradleProperty("polyfrost.maven.token").orNull
            }
        }
    }
}
