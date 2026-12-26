import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    `java-library`
    `maven-publish`
}

group = "org.polyfrost.gradle"
version = rootDir.resolve("../VERSION").readText().trim()

val errorProneVersion = "2.53.0"
val junitVersion = "6.1.3"

val javacPackages = listOf("api", "code", "comp", "file", "main", "model", "parser", "processing", "tree", "util")
val javacExports = javacPackages.map { "--add-exports=jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED" }
val javacOpens = listOf("code", "comp").map { "--add-opens=jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED" }

java {
    withSourcesJar()
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

dependencies {
    compileOnly("com.google.errorprone:error_prone_check_api:$errorProneVersion")
    compileOnly("com.google.errorprone:error_prone_core:$errorProneVersion")
    implementation("org.polyfrost.gradle:annotations:$version")

    testImplementation("com.google.errorprone:error_prone_check_api:$errorProneVersion")
    testRuntimeOnly("com.google.errorprone:error_prone_core:$errorProneVersion")
    testImplementation("com.google.errorprone:error_prone_test_helpers:$errorProneVersion")
    testImplementation("org.junit.jupiter:junit-jupiter:$junitVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:$junitVersion")
    testImplementation("net.fabricmc:sponge-mixin:0.17.3+mixin.0.8.7") { isTransitive = false }
    testImplementation("io.github.llamalad7:mixinextras-common:0.5.4") { isTransitive = false }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all,-serial", "-Werror") + javacExports)
}

fun Test.useErrorProneTestSetup(javaVersion: Int) {
    useJUnitPlatform()
    jvmArgs(javacExports + javacOpens)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(javaVersion) }
    testLogging {
        events("failed", "skipped")
        exceptionFormat = TestExceptionFormat.FULL
    }
}

tasks.test { useErrorProneTestSetup(21) }

val testJava25 = tasks.register<Test>("testJava25") {
    description = "Runs the tests on Java 25."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useErrorProneTestSetup(25)
}

tasks.check { dependsOn(testJava25) }

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "mixin-lint"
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
