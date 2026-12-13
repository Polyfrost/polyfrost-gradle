# Quality and release without the mod plugin

`org.polyfrost.mod` sets up everything for a Stonecutter mod: Loom or ModDevGradle, the checks and the release tasks. Two parts of it also work on their own:

- `org.polyfrost.quality` gives any JVM project the same compiler checks, Detekt and formatting. Examples: PolyCompose's `:core` and `:compose-ui`, OneConfig's library modules, and OneConfig's Stonecutter trees, which keep their own Loom setup.
- `org.polyfrost.release` gives a build the Keep a Changelog checks, `releasePreflight` and `tagRelease`, and hooks them into the mod-publish and Maven publish tasks it finds. The build keeps its own jar and its own `publishMods { }` setup. Example: OneConfig's `bootstrap/`.

Neither can sit on a project that also has `org.polyfrost.mod` or `org.polyfrost.mod.root`, because those already include them. The build fails and names the plugin to remove.

## org.polyfrost.quality

```kotlin
plugins {
    kotlin("jvm")
    id("org.polyfrost.quality")
}

polyfrost {
    modId = "oneconfig"
    lint {
        warn("ReferenceEquality")
    }
}
```

On a project with the `java` plugin it adds:

- Error Prone with mixin-lint, the `annotations` jar and the same check list as mod nodes. `lint { error(...); warn(...); disable(...) }`, `javaWarningsAsErrors` and `kotlinWarningsAsErrors` work as in [the DSL reference](dsl.md). `modId` is optional. Without it, mixin-lint skips the prefix check. `NamedLocalOnObfuscated` runs only on a Stonecutter node, where the plugin knows the Minecraft version.
- For javac: `-Xlint:all` with `classfile` and `processing` turned off, `-Xmaxerrs 100000` and `-Xmaxwarns 100000`, and `-Werror` unless `lint { javaWarningsAsErrors = false }` or `-Ppolyfrost.lint.warnOnly=true` turns it off.
- With Kotlin: warnings as errors (unless `kotlinWarningsAsErrors = false` or `warnOnly`), extra warnings, progressive mode and `-Xrender-internal-diagnostic-names` for kotlinc, and Detekt with the curated config, `config/detekt/detekt.yml` and `config/detekt/baseline.xml` from the root project.

On any project it also adds:

- Spotless on the project's own `src/` for Kotlin and Java, and the wildcard import check. On a project outside Stonecutter, Spotless also removes unused imports and sorts the rest, and ktlint checks the project's own `*.kts` files. Java imports go in this order: other imports, then `java` and `javax`, then static imports. Kotlin imports follow ktlint's `intellij_idea` layout, `*,java.**,javax.**,kotlin.**,^`. On a Stonecutter controller (a project with `stonecutter.gradle.kts`), imports are left alone, as in a mod root, because import lines can sit inside Stonecutter conditions. The plugin looks for Stonecutter when it is applied, so list `id("dev.kikugie.stonecutter")` before `id("org.polyfrost.quality")` there. `format { ratchetFrom = ... }` limits Spotless to files changed since that ref. Without it, the project uses the root project's `ratchetFrom`, from `org.polyfrost.mod.root` or `org.polyfrost.quality`.
- On the root project, `.editorconfig` syncing and checking.
- The repository list of mod nodes, so the project can resolve the checks' own dependencies. Maven Local and the Polyfrost repos serve `org.polyfrost`, each loader or library repo serves only its own groups, Google serves `androidx`, and Maven Central comes last with no filter. Unlike on mod nodes, the group filters are not exclusive, so the project's own repositories can still serve those groups. Ornithe nodes' LWJGL-only Maven Central entry is not added. Because the project now declares repositories, Gradle's default `PREFER_PROJECT` mode ignores the `dependencyResolutionManagement` repositories in `settings.gradle.kts` for it, and `FAIL_ON_PROJECT_REPOS` fails the build. Add any other repository the project needs to its own `repositories { }` block.

The Error Prone and Compose rules versions come from the plugin's own catalog. The cross-node unused import check, `polyfrostUnusedImports`, is not part of this plugin.

On a Stonecutter node, the sources live in the Stonecutter root, so Spotless and the wildcard import check are skipped there. Apply the plugin to the Stonecutter root as well to check them. Detekt runs only on the active node (every node on CI or with `-Ppolyfrost.allNodes=true`), and the version exemptions in [Checks](checks.md#quality) follow the node's Minecraft version.

Every subproject with the plugin gets `polyCheckNode` and `polyFixNode`. The root project gets `polyCheck`, `polyFix`, `polyCheckSource`, `polyFixSource` and `polyCheckReport`. The root's own checks go into `polyCheckSource`. `polyCheck` runs them all and prints one summary, as in a mod. `-Ppolyfrost.lint.warnOnly=true` works the same way.

## org.polyfrost.release

```kotlin
plugins {
    id("org.polyfrost.release")
}

polyfrost {
    release {
        push = false
    }
}
```

Apply it to the root project only. On any other project the build fails. It adds:

- `changelogLint`, `changelogRequireEntry`, `validateChangelog` and `patchChangelog` for the root `CHANGELOG.md`.
- `releasePreflight` and `tagRelease`, as described in [Releasing](releasing.md).
- `polyCheck`, `polyFix`, `polyCheckSource`, `polyFixSource` and `polyCheckReport` on the root, with the changelog checks in `polyCheckSource`.
- In every project with the mod-publish plugin: each upload and `publishMods` depend on `releasePreflight`, and `publishMods { }` gets the changelog section as its changelog, the release type from the version, and the version itself, unless the project sets them. Without a section the changelog is "No changelog provided.". A dry-run upload prints the changelog it would send and writes it to `build/publishMods/<task>-changelog.md`.
- In every project with `maven-publish`: each publish task depends on `releasePreflight`.

The version comes from `mod.version` in `stonecutter.properties.toml` or `gradle.properties`, or else the root project's `version`. `publish.modrinth`, `publish.curseforge` and the tokens are read from the same places. When any of them is missing, `releasePreflight` is a dry run and only warns. `tagRelease` skips the tag when any upload in the build was a dry run, or when the build runs no upload and `releasePreflight` would be a dry run.
