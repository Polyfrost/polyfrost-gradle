# Tasks and Gradle properties

## Tasks

Root tasks run on the Stonecutter root, e.g. `./gradlew polyCheck`. Node tasks run per node, e.g. `./gradlew :26.3-fabric:build`.

### Everyday

| Task | Project | What it does |
|---|---|---|
| `polyCheck` | root | Runs `polyCheckSource` and `polyCheckNode` for the active node, or for every node on CI or with `-Ppolyfrost.allNodes=true`. Then prints the report. |
| `polyFix` | root | Runs `polyFixSource` and `polyFixNode` for the same nodes. |
| `polyCheckSource` | root | Source-tier checks. See [Check tiers](checks.md#check-tiers). |
| `polyFixSource` | root | `spotlessKotlinApply`, `spotlessJavaApply`, `syncEditorconfig`, `syncGitattributes`. |
| `polyCheckNode` | node | Node-tier checks for that node. |
| `polyFixNode` | node | Node-tier fixes. A mod node has none. |
| `polyCheckReport` | root | Prints one line per problem, writes the summary. Runs automatically after every check task. |
| `polyfrostRules` | root | Prints every rule with its ID, tool, severity, why and fix, including mixin-lint's. |
| `printVersions` | root | Prints every node as a JSON array, for CI matrices. |
| `generateBuildInfo` | node | Writes `<modid>-build.properties`, which says whether this is a beta build. |
| `buildAndCollect` | node | Builds the mod and sources jars and copies them to root `build/libs/<mod.version>/`. |
| `generateModsToml` | node | NeoForge and Forge only. Writes `META-INF/neoforge.mods.toml` or `META-INF/mods.toml` from `fabric.mod.json`. Not registered when `src/main/resources` has a hand-written one. |
| `generateAccessTransformer` | node | NeoForge and Forge only. Writes the access transformer made from `<modid>.ct`, when it has entries to convert. |
| `generateSrgAccessTransformer` | node | Forge 1.20.1 only. Turns that access transformer into SRG names. |

### Formatting and hooks

| Task | Project | What it does |
|---|---|---|
| `spotlessKotlinCheck` / `spotlessKotlinApply` | root | ktlint over `src/**/*.kt`. With `org.polyfrost.quality` outside Stonecutter, also over the project's `*.kts` files, with import ordering and unused-import removal on. |
| `spotlessJavaCheck` / `spotlessJavaApply` | root | The Eclipse formatter over `src/**/*.java`, with Stonecutter comment lines left alone. With `org.polyfrost.quality` outside Stonecutter, unused imports are removed and imports sorted first. |
| `syncEditorconfig` | root | Writes the `.editorconfig` the plugin owns. |
| `editorconfigCheck` | root | Fails when `.editorconfig` is missing or stale. |
| `syncGitattributes` | root | Writes `.gitattributes` when that changes no tracked file's line endings. |
| `installGitHooks` | root | Adds `polyPreCommit` to the git `pre-commit` hook and keeps any hook already there. Opt-in, once per clone. |
| `polyPreCommit` | root | `spotlessKotlinCheck` and `spotlessJavaCheck` on staged Kotlin and Java files, plus `changelogLint`. |
| `writeProblemMatcher` | root | Writes `build/polyfrost/problem-matcher.json`. On GitHub Actions it also prints `::add-matcher::`. |

### Quality

| Task | Project | What it does |
|---|---|---|
| `polyfrostWildcardImports` | root | Fails on wildcard imports in `src/`, including commented-out ones. Every node's `check` depends on it. |
| `polyfrostSuppressionReasons` | root | Fails on `@SuppressWarnings` and `@Suppress` without a comment that says why, in `src/`, commented-out code and build scripts. Every node's `check` depends on it. |
| `polyfrostInlineStonecutter` | root | Fails on Stonecutter comments in the middle of a line, also in commented-out code. Every node's `check` depends on it. |
| `polyfrostForgePackages` | root | Fails on `net.minecraftforge.` names and `MinecraftForge.EVENT_BUS` in `src/` while `forgePackages()` is on and the mod has Forge nodes. Finds nothing while a Forge node is active. Every node's `check` depends on it. |
| `polyfrostUnusedImports` | root | Fails on imports unused on every node. Depends on every node's report. |
| `polyfrostCode` | node | Fails on raw OpenGL and Vulkan calls, raw GLFW and SDL constants, and threads that are not daemons, in the compiled code. |
| `polyfrostUnusedImportReport` | node | Writes the imports unused on that node from its Stonecutter-processed sources. |
| `polyfrostDetektConfig` | node | Writes the curated Detekt config. Kotlin only. |
| `detekt` | node | Runs the type-resolved Detekt tasks on the active node, or on every node on CI or with `-Ppolyfrost.allNodes=true`. Kotlin only. |

### Validation

| Task | Project | What it does |
|---|---|---|
| `validateJsonResources` | node | Every processed `.json` and `.mcmeta` is strict JSON. |
| `validateMixinConfigs` | node | Settings of every mixin config `fabric.mod.json` loads. |
| `validateMixins` | node | Every `@Mixin` class is listed, and every listed class exists. |
| `validateModJson` | node | `fabric.mod.json` fields, entrypoints, referenced files and dependency bounds. NeoForge and Forge skip the entrypoint check. |
| `validateModEntry` | node | NeoForge and Forge only. A class is annotated `@Mod("<modid>")`. |
| `validateShaders` | node | Shaders start with their `#version` line, and on 26.3 and newer their inputs and outputs have locations. |
| `validateLang` | node | Lang keys against the keys the code uses. |
| `validateAccessWidener` | node | Loom's task, wired into `check` and `polyCheckNode` when Loom registers it. |
| `checkIntegrations` | node | `fabric.mod.json` `depends` matches `integration(...)`. |

### Tests

| Task | Project | What it does |
|---|---|---|
| `test` | node | Unit tests, plus the generated `MixinTest` on Fabric and Ornithe. |
| `generatePolyfrostTests` | node | Writes `MixinTest` and the test bootstrap. |
| `prodSmokeTest` | node | Launches the production jar with a smoke mod that audits every mixin. Fabric, Ornithe and Forge 1.20.1. On NeoForge it fails with a message. Not part of `check`. |
| `generatePolyfrostSmokeMod` / `polyfrostSmokeJar` | node | Build the smoke mod. |
| `polyfrostStrictModJar` | node | Copies the released jar with its mixins required again, for `prodSmokeTest`. |

### API

| Task | Project | What it does |
|---|---|---|
| `apiJar` / `apiSourcesJar` | node | API-only jars from `src/api`. |
| `remapApiJar` / `remapApiSourcesJar` | node | Remapped API jars, on Fabric and Ornithe below 26.1 only. |
| `checkKotlinAbi` / `updateKotlinAbi` | node | Kotlin ABI check and dump update, when `api()` and Kotlin are both used. |

### Changelog and release

| Task | Project | What it does |
|---|---|---|
| `changelogLint` | root | Checks `CHANGELOG.md` against Keep a Changelog. |
| `changelogRequireEntry` | root | On pull requests, fails when a `src/` directory outside `buildSrc/` changed but `[Unreleased]` did not. |
| `validateChangelog` | root | Checks for a dated, non-empty section for `mod.version`. |
| `patchChangelog` | root | Moves `[Unreleased]` into `## [<mod.version>] - <today>`. |
| `releasePreflight` | root | Git and changelog checks before any upload. Every publish task depends on it. |
| `prepareRelease` | every project | Builds and checks the files that project uploads. No upload starts before all of these in the build are done. |
| `publishMods` | node | Uploads to Modrinth, CurseForge and GitHub. Running it from the root runs it on every node. |
| `publishModrinth` / `publishCurseforge` | node | One platform. A node that does not publish to a platform gets an empty task of the same name. |
| `publishGithub` | root, node | On the root, creates the GitHub release. On a node, adds that node's jar and sources jar to it. |
| `publish` | node | Maven publishing, when `publishing { maven = true }` or `api()` is used. |
| `tagRelease` | root | Creates and pushes the annotated tag `v<mod.version>`. Skips the tag on a dry run. |

## Gradle properties

Pass these with `-P<name>=<value>` or put them in `gradle.properties`.

| Property | Default | Effect |
|---|---|---|
| `polyfrost.namespace` | unset | Reads this build's `polyfrost.*` properties under another prefix. See [Property namespace](#property-namespace). |
| `polyfrost.beta` | `false` | `true` makes a [beta build](releasing.md#beta-builds). `POLYFROST_BETA=true` (or `<NAMESPACE>_BETA`) does the same. |
| `polyfrost.allNodes` | `false` | `true` makes `polyCheck` and `polyFix` cover every node. |
| `polyfrost.lint.warnOnly` | `false` | `true` turns failures into warnings: no `-Werror`, no Kotlin `allWarningsAsErrors`, `-XepAllErrorsAsWarnings`, Detekt `ignoreFailures`, and import checks that only warn. For migration only. |
| `polyfrost.format.files` | unset | Comma- or newline-separated list of `.kt` and `.java` files under `src/` for Spotless to check. The pre-commit hook sets it. |
| `polyfrost.baseRef` | `GITHUB_BASE_REF` | Base ref for `changelogRequireEntry`. Unset and no env var means the check is skipped. |
| `polyfrost.skipChangelog` | unset | Skips `changelogRequireEntry` in a local run. For a pull request, see [Releasing](releasing.md#step-by-step). |
| `polyfrost.publish.dryRun` | unset | Forces a dry run for Modrinth, CurseForge, GitHub and Maven. |
| `polyfrost.release.branch` | `origin/HEAD` | Default branch for `releasePreflight`. It wins over `origin/HEAD`. Without either, the plugin asks `git ls-remote --symref origin HEAD`. |
| `polyfrost.release.noPush` | unset | `tagRelease` creates the tag but does not push it. |
| `polyfrost.maven.url` | `<maven.base>/releases` | Maven target. A `file:` URL publishes there without credentials and is never a dry run. |
| `polyfrost.maven.base` | `https://repo.polyfrost.org`, none in a namespaced build | Base URL. The default repository publishes to `<base>/releases`, and `publishing { mavenRepositories("a", "b") }` to `<base>/a` and `<base>/b`. `maven.url` wins over it. |
| `polyfrost.group` | `org.polyfrost`, none in a namespaced build | Maven group for a mod without `mod.group`, and for `integration(...)` without a `group`. |
| `polyfrost.smoke.force` | `false` | `true` launches `prodSmokeTest` even when another game client is running. |
| `autoWorld` | unset | Dev runs join this singleplayer world. |
| `polyfrost.modrinth.token` / `polyfrost.curseforge.token` / `polyfrost.github.token` | unset | Upload tokens. Keep them in the user `gradle.properties`, never in a repo. |
| `polyfrost.maven.username` / `polyfrost.maven.token` | unset | Maven credentials. |
| `publish.modrinth.compose-bundle` / `publish.curseforge.compose-bundle.slug` | unset | Compose bundle slug to require, when the Compose compiler plugin is applied. |
| `kotlin.daemon.jvmargs` | the Gradle daemon's `-Xmx`, or `-Xmx4G` | JVM arguments for the Kotlin daemon. The plugin swaps any garbage collector flag in it for its own G1 flags. |
| `detekt.use.worker.api` | unset | Anything but `true` makes the root print a `core.daemon-args` warning, because Detekt then runs inside the Gradle daemon. |
| `org.gradle.mirror.maven.settings` | unset | Anything but `true` makes the root print a `core.daemon-args` warning, because Gradle then ignores the Maven mirrors in `~/.m2/settings.xml` that CI sets up. |

`polyfrost.skipChangelog`, `polyfrost.publish.dryRun` and `polyfrost.release.noPush` count as on for any value except `false`. `-Ppolyfrost.publish.dryRun` alone turns it on. The other boolean properties need `true`.

The `core.daemon-args` warning also lists any G1, `--add-exports` and `--add-opens` flags missing from `org.gradle.jvmargs`, with the line to paste.

## Property namespace

A build outside Polyfrost can keep its own settings, tokens and Maven target apart from Polyfrost's. Set a namespace in the project's `gradle.properties`:

```properties
polyfrost.namespace=acme
```

The plugin then reads every `polyfrost.<name>` property on this page as `acme.<name>` instead, like `-Pacme.publish.dryRun` and `-Pacme.allNodes=true`. It never falls back to the `polyfrost.*` key. When a `polyfrost.<name>` flag is set anyway, the build ignores it and warns once, naming the `acme.<name>` key to set. Messages, dry-run reasons and the pre-commit hook from `installGitHooks` use the namespaced names, so re-run `installGitHooks` after changing the namespace.

The user `gradle.properties` is shared by every build on the machine, so it can hold Polyfrost's tokens and your own side by side. The upload tokens, the Maven login, `maven.url` and `maven.base` are ignored without a warning, so an `acme` build never uploads with Polyfrost's tokens or to Polyfrost's repository.

What else changes in a namespaced build:

- Maven: without `acme.maven.url` or `acme.maven.base`, Maven publishing is a dry run. There is no default repository.
- Group: a mod without `mod.group` uses `acme.group`, and the build fails when neither is set. Integrations use the same default group (see [API and integrations](api.md)).
- Beta builds: the environment variable is `ACME_BETA`. The namespace is upper-cased and every other character becomes `_`, so `my-org.mods` reads `MY_ORG_MODS_BETA`. `POLYFROST_BETA` is ignored, with a warning unless it is empty or `false`.

`polyfrost.namespace` itself is never namespaced. `polyfrost` or an empty value means no namespace. The value takes letters, digits, `-`, `_` and dots between parts, and anything else fails the build. Keys without the `polyfrost.` prefix, like `autoWorld`, `publish.*` and `mod.*`, are not affected.

Environment variables the plugin reads: `POLYFROST_BETA`, or `<NAMESPACE>_BETA` in a namespaced build (see [Beta builds](releasing.md#beta-builds)), `CI` (`true` makes `polyCheck` cover every node and skips the running-client guard of `prodSmokeTest`), `GITHUB_ACTIONS` (prints GitHub annotations and registers the problem matcher), `GITHUB_BASE_REF`, and `DISPLAY` (on Linux, the Forge `prodSmokeTest` runs under `xvfb-run` when it is empty).
