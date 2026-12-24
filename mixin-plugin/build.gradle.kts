plugins {
    `java-library`
    `maven-publish`
}

group = "org.polyfrost.gradle"
version = rootDir.resolve("../VERSION").readText().trim()

val mixinVersion = "0.17.3+mixin.0.8.7"
val asmVersion = "9.10.1"

java {
    withSourcesJar()
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

dependencies {
    compileOnly("net.fabricmc:sponge-mixin:$mixinVersion") { isTransitive = false }
    compileOnly("org.ow2.asm:asm-tree:$asmVersion")
    compileOnly("com.moulberry:mixinconstraints:1.2.0") { isTransitive = false }
    compileOnly("org.jspecify:jspecify:1.0.0")

    testImplementation("net.fabricmc:sponge-mixin:$mixinVersion") { isTransitive = false }
    testImplementation("org.ow2.asm:asm-tree:$asmVersion")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

tasks.withType<JavaCompile>().configureEach {
    // the oldest Java a supported Minecraft version runs on
    options.release = 17
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

// every mod that bundles the jar has to pass the license on with it
tasks.withType<Jar>().configureEach { from("LICENSE") }

tasks.jar {
    // Forge and NeoForge only show the game's classes to a library that asks to be loaded next to them
    manifest.attributes("FMLModType" to "GAMELIBRARY", "Automatic-Module-Name" to "org.polyfrost.mixin")
}

tasks.test { useJUnitPlatform() }

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "mixin-plugin"
            from(components["java"])
            pom {
                licenses {
                    license {
                        name = "MIT"
                        url = "https://opensource.org/license/mit"
                    }
                }
            }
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
