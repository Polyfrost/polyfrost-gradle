# polyfrost-gradle docs

The full reference for polyfrost-gradle. The [README](../README.md) has the short version.

- [Setting up a mod](setup.md): the four build files and the migration checklist
- [Nodes and loaders](loaders.md): node names, Fabric, Ornithe, NeoForge and Forge
- [DSL reference](dsl.md): every `polyfrost { }` block in settings, root and node scripts
- [Properties and the catalog](properties.md): where versions and IDs come from, and the catalog defaults
- [What the plugin configures](configures.md): what a node gets set up with
- [Tasks and Gradle properties](tasks.md): every task, `-P` property and environment variable
- [Checks](checks.md): check tiers, reports, quality, validation, formatting and tests
- [API and integrations](api.md): the `api` source set and `integration(...)`
- [mixin-lint](mixin-lint.md): the mixin checks and `@AllowInjector.<Check>`
- [Releasing](releasing.md): changelogs, the release steps and beta builds
- [Quality and release without the mod plugin](standalone.md): `org.polyfrost.quality` and `org.polyfrost.release` for libraries, plain subprojects and builds with their own Loom setup
- [CI](ci.md): the reusable mod workflow and this repo's own CI
- [Known limitations](limitations.md)

## Repository layout

The repo is an umbrella build. Each subdirectory is its own Gradle build, with its own `build/` and `.gradle/`.

| Directory | Artifact | What it is |
|---|---|---|
| `annotations/` | `org.polyfrost.gradle:annotations` | `@AllowInjector.<Check>(reason = ...)`, Java 8, SOURCE retention. |
| `mixin-lint/` | `org.polyfrost.gradle:mixin-lint` | Custom Error Prone checks for mixins, Java 21. |
| `mixin-plugin/` | `org.polyfrost.gradle:mixin-plugin` | The [mixin config plugin](configures.md#the-shared-mixin-plugin) bundled in every mod, Java 17, MIT license. |
| `plugin/` | `org.polyfrost.gradle:plugin` | The Gradle plugins, Kotlin, built with a Java 25 toolchain. |

`VERSION` holds the version of all four. Each build reads it with `rootDir.resolve("../VERSION")`. The plugin adds `mixin-lint`, `annotations` and `mixin-plugin` to mods at its own version, so always publish all four together.

Plugin IDs:

| ID | Applied in | Class |
|---|---|---|
| `org.polyfrost.mod.settings` | `settings.gradle.kts` | `PolyfrostSettingsPlugin` |
| `org.polyfrost.mod.root` | `stonecutter.gradle.kts` | `PolyfrostRootPlugin` |
| `org.polyfrost.mod` | `build.gradle.kts` (each node) | `PolyfrostModPlugin` |
| `org.polyfrost.quality` | any JVM project, or a Stonecutter root or node without the mod plugins | `PolyfrostQualityPlugin` |
| `org.polyfrost.release` | the root `build.gradle.kts` of a build without `org.polyfrost.mod.root` | `PolyfrostReleasePlugin` |
| `org.polyfrost.release.project` | every other project of that build, from `settings.gradle.kts`, with isolated projects on | `PolyfrostReleaseProjectPlugin` |

### Versions

Mods use `0.1.+`, so they get a new patch release without a commit. A patch release (`0.1.1`) must not break or fail a build that worked before. Anything that can, such as a new check that fails the build, a changed default or a removed option, needs a new minor version (`0.2.0`), and each mod moves to `0.2.+` on its own.

To release, set `VERSION` to the new version, commit, publish all four builds, and tag the commit `v<version>`. Then set `VERSION` to the next patch version with `-SNAPSHOT`.

### Building this repo

Run from the repo root. `mixin-lint` resolves `annotations` from `mavenLocal`, so publish `annotations` there first.

```sh
./gradlew -p annotations build publishToMavenLocal
./gradlew -p mixin-lint build publishToMavenLocal
./gradlew -p mixin-plugin build publishToMavenLocal
./gradlew -p plugin build publishToMavenLocal
```

- The plugin build needs a Java 25 toolchain installed. `mixin-lint` tests run on Java 21 (`test`) and Java 25 (`testJava25`, part of `check`), so it needs both.
- Some plugin tests only run when an environment variable is set: `POLYFROST_TEST_MOD` (path to a mod to copy, with `POLYFROST_TEST_NODE`, default `1.21.11`) and `POLYFROST_CHANGELOG_CORPUS` (with `POLYFROST_CHANGELOG_REPOS`).
- The builds publish to `polyfrostReleases` (`https://repo.polyfrost.org/releases`) and `polyfrostSnapshots` (`https://repo.polyfrost.org/snapshots`) with `-Ppolyfrost.maven.username` and `-Ppolyfrost.maven.token`.
