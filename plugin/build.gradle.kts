import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    `kotlin-dsl`
    `maven-publish`
}

group = "org.polyfrost.gradle"
version = rootDir.resolve("../VERSION").readText().trim()

val loomVersion = "1.19.7"
val kotlinVersion = "2.5.0"

java {
    withSourcesJar()
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

dependencies {
    implementation("dev.kikugie:stonecutter:0.10")
    implementation("dev.kikugie:loom-back-compat:0.4.4")
    implementation("dev.kikugie.fletching-table:fletching-table.mixin:0.2.0-beta.3")
    implementation("net.fabricmc:fabric-loom:$loomVersion")
    implementation("net.ornithemc:ploceus:1.19.2")
    implementation("org.polyfrost:moddev-gradle:2.0.153")
    implementation("me.modmuss50:mod-publish-plugin:2.2.0")
    implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
    implementation("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$kotlinVersion")
    implementation("dev.detekt:detekt-gradle-plugin:2.0.0-alpha.8")
    implementation("net.ltgt.gradle:gradle-errorprone-plugin:5.2.0")
    implementation("com.diffplug.spotless:spotless-plugin-gradle:8.11.0")
    implementation("org.jetbrains.intellij.plugins:gradle-changelog-plugin:2.5.0")
    implementation("org.gradle.toolchains:foojay-resolver:1.0.0")
    implementation("org.ow2.asm:asm:9.11.1")
    implementation("org.ow2.asm:asm-tree:9.11.1")
    implementation("com.google.code.gson:gson:2.14.0")

    testImplementation(gradleTestKit())
    testImplementation("org.eclipse.jdt:org.eclipse.jdt.core:3.47.0")
    testImplementation("com.pinterest.ktlint:ktlint-rule-engine:1.8.0")
    testImplementation("com.pinterest.ktlint:ktlint-ruleset-standard:1.8.0")
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

gradlePlugin {
    plugins {
        create("settings") {
            id = "org.polyfrost.mod.settings"
            implementationClass = "org.polyfrost.gradle.PolyfrostSettingsPlugin"
        }
        create("root") {
            id = "org.polyfrost.mod.root"
            implementationClass = "org.polyfrost.gradle.PolyfrostRootPlugin"
        }
        create("mod") {
            id = "org.polyfrost.mod"
            implementationClass = "org.polyfrost.gradle.PolyfrostModPlugin"
        }
        create("quality") {
            id = "org.polyfrost.quality"
            implementationClass = "org.polyfrost.gradle.PolyfrostQualityPlugin"
        }
        create("release") {
            id = "org.polyfrost.release"
            implementationClass = "org.polyfrost.gradle.PolyfrostReleasePlugin"
        }
        create("releaseProject") {
            id = "org.polyfrost.release.project"
            implementationClass = "org.polyfrost.gradle.PolyfrostReleaseProjectPlugin"
        }
    }
}

tasks.processResources {
    val info = mapOf(
        "version" to project.version.toString(),
        "loomVersion" to loomVersion,
        "kotlinVersion" to kotlinVersion,
    )
    inputs.properties(info)
    filesMatching("org/polyfrost/gradle/plugin.properties") { expand(info) }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        showStackTraces = true
        showStandardStreams = true
        exceptionFormat = TestExceptionFormat.FULL
    }
}

publishing {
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
