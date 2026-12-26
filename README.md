# polyfrost-gradle

polyfrost-gradle is the shared build for Polyfrost's Stonecutter mods. A mod's `build.gradle.kts` is a few lines long, and every mod gets the same loaders, checks, tests and release flow. When a check fails, its message says what is wrong and how to fix it.

The full reference, with every option, task and rule, starts at [docs/README.md](docs/README.md).

## What's in here

- `plugin/` has six Gradle plugins. `org.polyfrost.mod.settings` goes in `settings.gradle.kts`, `org.polyfrost.mod.root` in `stonecutter.gradle.kts` and `org.polyfrost.mod` on each version node. `org.polyfrost.quality` and `org.polyfrost.release` bring the checks and the release flow to builds that don't use the mod plugin (see [Quality and release without the mod plugin](docs/standalone.md)), and `org.polyfrost.release.project` is the per-project part of `org.polyfrost.release` for isolated projects.
- `mixin-lint/` is a set of Error Prone checks for mixins.
- `annotations/` holds `@AllowInjector.<Check>`, for the rare injector that has a real reason to break one mixin-lint rule.
- `mixin-plugin/` is the mixin config plugin bundled in every mod. It keeps mixins for mods that aren't installed from filling the log. It's under the [MIT license](mixin-plugin/LICENSE), so any mod can ship it.

The four projects share the version in `VERSION` and are published to repo.polyfrost.org.

## Loaders and versions

Nodes are named `<minecraft version>-<loader>`, like `1.21.11-fabric`. You pick the loaders and the plugin builds the node list from the versions it knows.

- Fabric on 1.21.1, 1.21.11 and 26.1 to 26.4 (and 1.20.1 when you add it), through Fabric Loom
- Ornithe on 1.8.9, through Ploceus and Feather mappings
- NeoForge on 1.21.1, through Polyfrost's ModDevGradle fork
- Forge on 1.20.1 only, through ModDevGradle's `legacyforge` plugin with SRG reobf. Newer versions use NeoForge.

`fabric.mod.json` stays the only metadata file a mod writes. On NeoForge and Forge the plugin generates `mods.toml` from it, turns the class tweaker into an access transformer, adds Kotlin for Forge for Kotlin mods and checks that a class carries `@Mod`. Sources share Stonecutter conditions like `//? if neoforge {` and `//? if forgelike {`.

## Setting up a mod

In `settings.gradle.kts`:

```kotlin
plugins {
    id("org.polyfrost.mod.settings") version "0.2.+"
}

polyfrost {
    loaders("ornithe", "fabric", "neoforge")
}
```

In `stonecutter.gradle.kts`:

```kotlin
plugins {
    id("org.polyfrost.mod.root")
}

stonecutter active "26.4-fabric" /* [SC] DO NOT EDIT */
```

In `build.gradle.kts`:

```kotlin
plugins {
    id("org.polyfrost.mod")
    kotlin("jvm")
}

polyfrost {
    oneconfig()
}
```

`stonecutter.properties.toml` only needs `mod.id`, `mod.name`, `mod.version` and the publish IDs. Dependency versions for every node come from the plugin's catalog. The settings file also needs the repository block from [Setting up a mod](docs/setup.md), and Gradle has to run on JDK 25.

## Checks

Run `./gradlew polyCheck` before pushing, and `./gradlew polyFix` for what can be fixed for you. Locally they cover the active node plus the shared sources. CI covers every node.

- Java compiles with `-Werror`, Error Prone and NullAway, and Kotlin with warnings as errors, `extraWarnings` and `progressiveMode`
- mixin-lint catches `@Redirect`, `@Overwrite`, `@ModifyConstant`, `@ModifyArgs`, overrides of target methods, cancellable injects that should be wraps, missing `@Unique` and `<modid>$` prefixes, named locals on obfuscated versions, `original.call(...)` mistakes, Java classes that could be Kotlin, and `INSTANCE` or `Companion` in Java where a static member does it
- Detekt on Kotlin, with the Compose rules when Compose is used
- Mixin configs, `fabric.mod.json`, lang files and JSON resources are validated against the compiled classes
- Wildcard and unused imports are caught across every version, Stonecutter comments included
- Every `@SuppressWarnings` and `@Suppress` needs a comment saying why
- Kotlin goes through ktlint and Java through the Eclipse formatter, both with Spotless: annotations on their own lines, parameters and arguments on one line or one per line, no extra blank lines, and an `.editorconfig` that is kept in sync

`./gradlew installGitHooks` adds a pre-commit hook that runs the changelog check and Spotless on staged Kotlin and Java files. A hook that is already there keeps running.

Fabric and Ornithe nodes also get a generated `MixinTest` that audits each mixin against the real game. Fabric, Ornithe and Forge 1.20.1 nodes get `prodSmokeTest`, which launches the production jar.

## Releasing

Changelogs follow Keep a Changelog. `patchChangelog` turns `[Unreleased]` into the new version, and `publishMods tagRelease` uploads the jars and sources jars to Modrinth and CurseForge, tags `v<version>` in git, then, with `publish.github` set, makes a GitHub release on that tag with every jar. Before anything uploads, `releasePreflight` checks for a clean tree, a commit pushed to the default branch, an unused tag and a dated changelog section. A missing ID or token turns the whole thing into a dry run, and `-Ppolyfrost.publish.dryRun` does the same on purpose.

Beta builds are for testers. `-Ppolyfrost.beta=true` gives a `-beta` version and a `<modid>-build.properties` file the mod can read at runtime, for things like a staging backend. A beta build can never be released.

## API

`polyfrost { api() }` adds a `src/api` source set that's published on its own with a Kotlin ABI check, so other mods can build against it. `integration("<modid>")` is the other side of that.

## CI

Mods call the reusable workflow in `.github/workflows/mod-ci.yml`. It builds every node in a matrix, runs the source checks once and uploads the jars and the summary. Problems show as annotations in the pull request. Pass `beta: true` for tester builds and `smoke-test: true` to run `prodSmokeTest`.

## Building this repo

```sh
./gradlew -p annotations build publishToMavenLocal
./gradlew -p mixin-lint build publishToMavenLocal
./gradlew -p mixin-plugin build publishToMavenLocal
./gradlew -p plugin build publishToMavenLocal
```

The plugin needs a Java 25 toolchain, and mixin-lint tests on Java 21 and 25.

Changes that can wait for the next release go to the `dev` branch, for example a new default for a dependency. Merge `dev` into `main` before a release.
