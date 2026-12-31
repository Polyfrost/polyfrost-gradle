# Setting up a mod

A migrated mod has four build files: `settings.gradle.kts`, `stonecutter.gradle.kts`, `build.gradle.kts` and `stonecutter.properties.toml`.

## settings.gradle.kts

A typical block:

```kotlin
pluginManagement {
    repositories {
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://repo.polyfrost.org/releases") { name = "PolyfrostReleases" } }
            filter { includeGroupAndSubgroups("org.polyfrost") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.fabricmc.net/") { name = "FabricMC" } }
            filter { includeGroupAndSubgroups("net.fabricmc") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.ornithemc.net/releases") { name = "OrnitheMC" } }
            filter {
                includeGroupAndSubgroups("net.ornithemc")
                includeGroup("io.github.gaming32")
            }
        }
        exclusiveContent {
            forRepository { maven("https://maven.kikugie.dev/releases") { name = "KikuGie" } }
            filter { includeGroup("dev.kikugie") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.kikugie.dev/snapshots") { name = "KikuGieSnapshots" } }
            filter { includeGroup("dev.kikugie.fletching-table") }
        }
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter {
                includeGroup("me.modmuss50")
                includeGroup("net.ltgt.gradle")
                includeGroup("org.jetbrains.intellij.plugins")
                includeGroup("org.gradle.toolchains")
                includeGroup("gradle.plugin.org.jetbrains.gradle.plugin.idea-ext")
            }
        }
    }
}

plugins {
    id("org.polyfrost.mod.settings") version "0.2.+"
}
```

- The repo list covers what `plugin/settings.gradle.kts` resolves the plugin's own dependencies from, plus the Polyfrost repo that hosts the plugin. KikuGie's snapshots repo hosts Fletching Table.
- Every repo but Maven Central is limited to its own groups with `exclusiveContent`, so Gradle never asks an unrelated repo for a package. Do the same for any repo you add.
- Never add an unfiltered `gradlePluginPortal()`. The portal redirects everything it doesn't host to Maven Central, which skips the mirror CI sets up.
- Gradle itself must run on JDK 25 or newer. The plugin is compiled with a Java 25 toolchain and uses Stonecutter 0.10.
- `0.2.+` is the newest `0.2` release, which never needs changes to the build (see [Versions](README.md#versions)). Gradle looks for a new one once a day, or right away with `--refresh-dependencies`. The reusable CI workflow looks on every run.
- Keep the snapshots repo and `mavenLocal()` out of this block, because `0.2.+` would pick up snapshots from them. To test a snapshot, set its exact version and add `maven("https://repo.polyfrost.org/snapshots")`, or `mavenLocal()` for a local build made with the three `publishToMavenLocal` commands from [Building this repo](../README.md#building-this-repo). Both need the `org.polyfrost` filter above. Don't commit that.
- The settings plugin applies Stonecutter, `dev.kikugie.loom-back-compat` and the foojay toolchain resolver itself, at the versions on its classpath. Remove those from the mod's `plugins {}` block.
- The node list defaults to the standard set (see [Nodes and loaders](loaders.md)). Change it with `polyfrost { loaders(...) }`, `minecraft(...)`, `exclude(...)` or `versions(...)` here.
- `rootProject.name` is set from `mod.name` in `stonecutter.properties.toml`. Do not set it by hand.
- Each node project gets its repositories from the plugin. Do not set a `repositoriesMode` that rejects project repositories.

## stonecutter.gradle.kts

```kotlin
plugins {
    id("dev.kikugie.stonecutter")
    id("org.polyfrost.mod.root")
}

stonecutter active "26.4-fabric" /* [SC] DO NOT EDIT */

polyfrost {
    replacements {
        legacyNames()
        classTweakerNamed()
    }
    release { push = true }
}
```

- `org.polyfrost.mod.root` applies Stonecutter on the root itself, so `id("dev.kikugie.stonecutter")` is optional.
- The plugin registers the `publishModrinth` and `publishCurseforge` task ordering itself. Remove any `stonecutter { tasks { order(...) } }` block.
- Replace the hand-written replacement blocks with the opt-in sets under `replacements { }`. `forgePackages()` is on by default. Turn it off with `forgePackages(false)` (see [Nodes and loaders](loaders.md)).
- `release { push = true }` is the default. Run `./gradlew spotlessApply` once so every file matches the shared style. `format { ratchetFrom = ... }` would limit Spotless to files changed since a ref, but then Gradle rebuilds the configuration cache after every commit.

## build.gradle.kts

```kotlin
plugins {
    id("org.polyfrost.mod")
    kotlin("jvm")
}

polyfrost {
    oneconfig()
}
```

- `oneconfig()` with no arguments adds only the OneConfig bundle `org.polyfrost.oneconfig:<mc>-<loader>`. List modules to add them too, e.g. `oneconfig("config", "config-impl", "hud")`.
- Apply Kotlin and the Compose compiler plugin without a version. The plugin's classpath pins them (Kotlin `2.5.0`).
- Loom, Ploceus, ModDevGradle, mod-publish-plugin, Error Prone, Detekt and Spotless are applied by the plugin. Remove them from `plugins {}`.
- With Kotlin applied, Fabric and Ornithe uploads require `fabric-language-kotlin` on Modrinth and CurseForge, and NeoForge and Forge uploads require `kotlin-for-forge`. You don't list them under `publishing { }`.
- Mod-specific dependencies go in `dependencies {}`.

## stonecutter.properties.toml

Keep `mod.*` and `publish.*`, plus any per-mod overrides. Everything else has a default in the plugin's catalog.

```toml
mod.id = "polysprint"
mod.name = "PolySprint"
mod.version = "1.3.5"

publish.modrinth = "i9xRThb3"
publish.curseforge = "1147262"
```

## gradle.properties

```properties
org.gradle.jvmargs=-Xmx4G -XX:+UseG1GC -XX:G1PeriodicGCInterval=60000 -XX:-G1PeriodicGCInvokesConcurrent --add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED --add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED --add-exports=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED --add-exports=jdk.compiler/com.sun.tools.javac.model=ALL-UNNAMED --add-exports=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED --add-exports=jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED --add-exports=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED --add-exports=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED --add-opens=jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED --add-opens=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED
org.gradle.parallel=true
org.gradle.caching=true
org.gradle.configuration-cache=true
org.gradle.isolated-projects=true
org.gradle.internal.isolated-projects.configure-on-demand=tasks
org.gradle.kotlin.dsl.allWarningsAsErrors=true
detekt.use.worker.api=true
org.gradle.mirror.maven.settings=true
```

- The `--add-*` flags let Error Prone run inside the daemon. Without them every Java compile forks its own javac, and Gradle keeps one alive per node until the daemon stops.
- The G1 flags run a full GC once the daemon has been idle for a minute, so it hands its heap back after a build. The plugin gives the Kotlin daemon the same G1 flags, on top of `kotlin.daemon.jvmargs` when set, or else the `-Xmx` above.
- `detekt.use.worker.api=true` runs Detekt in its own process. Inside the daemon it keeps its memory and holds jars open, so `clean` fails on Windows. That process gets a 2 GB heap, and only one runs at a time. It analyzes files on one thread per CPU core, up to 8. `detekt { analysisSessions = 4 }` in a build script changes that.
- `org.gradle.mirror.maven.settings=true` makes Gradle use the Maven mirrors in `~/.m2/settings.xml`. The CI workflows set up a Maven Central mirror there.
- `org.gradle.caching=true` lets a clean build, or another worktree of the same mod, reuse compile and test outputs.
- `org.gradle.configuration-cache=true` skips configuration when nothing changed, `org.gradle.isolated-projects=true` configures the nodes in parallel (see [Known limitations](limitations.md#isolated-projects)), `org.gradle.internal.isolated-projects.configure-on-demand=tasks` makes `./gradlew :<node>:build` configure only that node instead of all of them (see [Configure on demand](limitations.md#configure-on-demand)), and `org.gradle.kotlin.dsl.allWarningsAsErrors=true` fails on build script warnings, as the sources already do.
- `org.polyfrost.mod.root` warns (rule `core.daemon-args`) when the flags, the Detekt line or the mirror line are missing, and prints the lines to add. Run `./gradlew --stop` once after changing `org.gradle.jvmargs`.
- Each node's `test` boots Minecraft in its own JVM. At most two test JVMs run at once, so a full build doesn't start one per node.

## Migration checklist

- Rename nodes to `<mc>-<loader>`, in `stonecutter active` and in any `versions/<node>/` files.
- Remove `loomx.loom_version`. The settings plugin fails the build when it is set.
- Remove catalog keys whose value matches the catalog, and keep the ones that differ.
- Delete the mod's own `MixinTest` and test `log4j2.xml`. The plugin generates `MixinTest` on Fabric and Ornithe, and the test `log4j2.xml` on Ornithe.
- Add `/.editorconfig` to `.gitignore` and run `git rm --cached .editorconfig` if it is tracked. The plugin generates it, and a release fails while git lists it as changed.
- Replace `gradle.properties` with the block above, keeping any extra lines the mod needs.
- Run `./gradlew polyCheck` and fix what it reports.
