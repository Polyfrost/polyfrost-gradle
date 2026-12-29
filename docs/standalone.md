# Quality and release without the mod plugin

`org.polyfrost.mod` sets up everything for a Stonecutter mod: Loom or ModDevGradle, the checks and the release tasks. Two parts of it also work on their own:

- `org.polyfrost.quality` gives any JVM project the same compiler checks, Detekt and formatting. Examples: PolyCompose's `:core` and `:compose-ui`, OneConfig's library modules, and OneConfig's Stonecutter trees, which keep their own Loom setup.
- `org.polyfrost.release` gives a build the Keep a Changelog checks, `releasePreflight` and `tagRelease`, and, through `polyfrost { publishing { } }`, the same Modrinth, CurseForge and Maven setup as mod nodes. The build keeps its own jar. Example: OneConfig's Minecraft nodes and library modules.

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
- `polyfrostCode`, which fails on threads that are not daemons. Its other rules need Minecraft on the compile classpath.
- With Kotlin: warnings as errors (unless `kotlinWarningsAsErrors = false` or `warnOnly`), extra warnings, progressive mode and `-Xrender-internal-diagnostic-names` for kotlinc, and Detekt with the curated config, `config/detekt/detekt.yml` and `config/detekt/baseline.xml` from the root project.

On any project it also adds:

- Spotless on the project's own `src/` for Kotlin and Java, the wildcard import check and the suppression reason check. On a project outside Stonecutter, Spotless also removes unused imports and sorts the rest, and ktlint checks the project's own `*.kts` files. Java imports go in this order: other imports, then `java` and `javax`, then static imports. Kotlin imports follow ktlint's `intellij_idea` layout, `*,java.**,javax.**,kotlin.**,^`. On a Stonecutter controller (a project with `stonecutter.gradle.kts`), imports are left alone, as in a mod root, because import lines can sit inside Stonecutter conditions. The plugin looks for Stonecutter when it is applied, so list `id("dev.kikugie.stonecutter")` before `id("org.polyfrost.quality")` there. `format { ratchetFrom = ... }` limits Spotless to files changed since that ref. Without it, the project uses the root project's `ratchetFrom`, from `org.polyfrost.mod.root` or `org.polyfrost.quality`.
- On the root project, a generated `.editorconfig`. Add it to `.gitignore`.
- The repository list of mod nodes, so the project can resolve the checks' own dependencies. Maven Local and the Polyfrost repos serve `org.polyfrost`, each loader or library repo serves only its own groups, Google serves `androidx`, and Maven Central comes last with no filter. Unlike on mod nodes, the group filters are not exclusive, so the project's own repositories can still serve those groups. Ornithe nodes' LWJGL-only Maven Central entry is not added. Because the project now declares repositories, Gradle's default `PREFER_PROJECT` mode ignores the `dependencyResolutionManagement` repositories in `settings.gradle.kts` for it, and `FAIL_ON_PROJECT_REPOS` fails the build. Add any other repository the project needs to its own `repositories { }` block.

A build with its own Ornithe Loom setup gets the shared Feather overrides (see [What the plugin configures](configures.md)) from `org.polyfrost.gradle.FeatherOverrides.file(project)`, with the plugin on the build script classpath:

```kotlin
mappings(ploceus.layeredMappings {
    mappings("net.ornithemc:feather-gen2:1.8.9+build.2:v2")
    mappings(FeatherOverrides.file(project))
})
```

The Error Prone and Compose rules versions come from the plugin's own catalog. The cross-node unused import check, `polyfrostUnusedImports`, is not part of this plugin.

On a Stonecutter node, the sources live in the Stonecutter root, so Spotless, the wildcard import check and the suppression reason check are skipped there. Apply the plugin to the Stonecutter root as well to check them. Detekt runs only on the active node (every node on CI or with `-Ppolyfrost.allNodes=true`), and the version exemptions in [Checks](checks.md#quality) follow the node's Minecraft version.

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
- On every Stonecutter controller: `publishModrinth` and `publishCurseforge` run one node at a time, as in a mod, and `publishMods` runs the nodes' `publishMods`. Nodes that don't upload to a platform get an empty task with its name. The controller gets the mod-publish plugin for its `publishMods`.

### Isolated projects

With Gradle's isolated projects on, the root project can't set up the others. Add this to `settings.gradle.kts`:

```kotlin
gradle.lifecycle.beforeProject {
    if (path != ":") pluginManager.apply("org.polyfrost.release.project")
}
```

`org.polyfrost.release.project` does the release setup of one project. It must reach every project, including those without other Polyfrost plugins, so that `releasePreflight` and `tagRelease` see every upload. When it is missing from one, the build fails and names the project. The plugin needs no version there, because it comes with `org.polyfrost.release`, from the root project's `plugins { }` or `buildSrc`. Without isolated projects the root sets up every project by itself, and the line does no harm.

### Publishing

A project that uploads a jar, or publishes to repo.polyfrost.org, says so with `polyfrost { publishing { } }`. It needs `org.polyfrost.release` on the root project; without it the build fails.

In a mod build, where the root has `org.polyfrost.mod.root`, a library subproject such as PolyCompose's `core` can use `publishing { mavenRepositories(...) }` as well. The mod nodes already upload the mod, so `loader` is not allowed there.

```kotlin
polyfrost {
    publishing {
        file = tasks.jar.flatMap { it.archiveFile }
        loader = "fabric"
        minecraftVersions("26.1", "26.1.1", "26.1.2")
        modrinth { requires("polycompose") }
        mavenRepositories("releases", "snapshots")
    }
}
```

| Member | Default | Meaning |
|---|---|---|
| `loader` | unset | `fabric`, `ornithe`, `neoforge` or `forge`. Setting it turns on Modrinth, CurseForge and GitHub uploads for the project and applies the mod-publish plugin. Set it inside `publishing { }`, not later. |
| `file` | unset | The jar to upload. Required with `loader`. |
| `sourcesFile` | unset | A sources jar to upload next to `file` on every platform. |
| `minecraftVersions(...)` | none | The Minecraft versions the jar runs on. Required with `loader`. |
| `displayName` / `versionNumber` | as in mods | Templates with the tokens from [the DSL reference](dsl.md). `{mc}` is the first Minecraft version. `{id}` comes from `mod.id`, or else `modId`, or else the root project's name. `{name}` comes from `mod.name`, or else `{id}`. |
| `releaseType` | from the version | `stable`, `beta` or `alpha`. |
| `fabricApi` | `true` | Whether Fabric uploads require Fabric API. |
| `modrinth { requires(...); optional(...) }`, `curseforge { ... }` | none | Extra dependencies, added to the automatic ones: Fabric API or OSL by loader, and Fabric Language Kotlin when the project has Kotlin. |
| `mavenRepositories(...)` | `polyfrost` | The repo.polyfrost.org repositories that the project's `maven-publish` publications go to, as in mods. The build still creates its own publications. |

Project IDs, tokens, dry runs and the forced dry run follow the same rules as mod nodes in [Releasing](releasing.md). Uploads with `loader` set always take their dry run from those rules. A project that applies the mod-publish plugin itself and configures `publishMods { }` by hand still works, with the checks above.

The version comes from `mod.version` in `stonecutter.properties.toml` or `gradle.properties`, or else the root project's `version`. When both are set, they must match. `publish.modrinth`, `publish.curseforge` and `publish.github` are read from the same places; the tokens only from Gradle properties, as in [Releasing](releasing.md). GitHub releases are off without `publish.github`. When another ID or every token is missing, `releasePreflight` is a dry run and only warns, unless some upload in the build is live anyway: a `publishMods` task whose own `dryRun` is off, or a real Maven repository. When only some tokens or the Maven login are missing, the release [skips those platforms](releasing.md#finish-a-release). With `-Ppolyfrost.publish.dryRun`, an upload task whose `dryRun` is still off fails before it uploads, so the build's `publishMods { dryRun }` has to follow that property. `tagRelease` skips the tag when any upload in the build was a dry run, or when the build uploads nothing for real and either skips a platform or `releasePreflight` would be a dry run.
