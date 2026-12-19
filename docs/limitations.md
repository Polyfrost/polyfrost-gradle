# Known limitations

- In Stonecutter builds, Java formatting never touches imports, comment text or line breaks, and never touches a line that follows a single-line Stonecutter condition. Those parts stay as written.
- Spotless is not part of `check`. It runs through `polyCheck`, `polyCheckSource`, `polyFix` and the pre-commit hook.
- The pre-commit hook checks working-tree files. It passes the staged file names to Spotless, but Spotless reads the files on disk, so unstaged edits to a staged file are checked too.
- Detekt runs on the active node only, and only with Kotlin. Code that only compiles on other nodes is not checked by Detekt.
- Compiler errors (javac, Error Prone, kotlinc) do not reach the summary and SARIF. They show in the build output, and on GitHub Actions through the problem matcher. The `loader.*` rules on NeoForge and Forge nodes also show only in the build output.
- In Stonecutter builds, unused imports are never removed automatically. `org.polyfrost.quality` removes them only on projects outside Stonecutter. Kotlin convention imports are always treated as used.
- The generated `MixinTest` supports Fabric 1.14.4+ and Ornithe 1.8.9 only. Other nodes, including NeoForge and Forge, skip it.
- `prodSmokeTest` runs on Fabric, Ornithe and Forge 1.20.1. On NeoForge nodes it fails with a message that it is not supported.
- NeoForge and Forge skip interface injection entries in `<modid>.ct`. Use a mixin that implements the interface instead.
- Stonecutter prints "should not be a buildable project" for the root, because Spotless applies the `base` plugin there. The build is not affected.
- `api()` must run during evaluation, and the ABI check needs Kotlin.
- The API publication ignores `publishing { maven }`. With `api()`, `publish` always includes the API artifact.
- `validateChangelog` is standalone. Publish tasks depend on `releasePreflight`, which runs the same section check.
- `polyfrostRules` resolves the mixin-lint jar to print a separate mixin-lint group. If it cannot be resolved, the task warns. The mixin-lint rules still show in the quality group, from the copy inside the plugin.
- `.gitattributes` is skipped when adding it would renormalise tracked files. Run `git add --renormalize .` in its own commit first.
- On Forge 1.20.1, mixins written in Kotlin get no refmap entries, so they fail in production. Write mixins in Java.
- On Forge 1.20.1, the `api()` jar is not reobfuscated.
- Polyfrost's reports, `buildAndCollect` and the Maven dry-run folder always use `build/` in the root project directory, even when the root project sets another build directory.

## Isolated projects

A mod can't turn on Gradle's [isolated projects](https://docs.gradle.org/current/userguide/isolated_projects.html) yet. polyfrost-gradle itself configures without violations and runs `build`, `check`, `polyCheck` and `polyFix` with it, as the functional tests do. Two plugins it applies still break every mod node:

| Plugin | Versions checked | Violation | Source |
|---|---|---|---|
| loom-back-compat | 0.4.2, 0.4.3 | Fabric and Ornithe nodes read `Gradle.extensions` | `LoomCompatProjectExtension` in `LoomCompatPlugin.kt` looks up the deprecated settings selector with `project.gradle.extensions.findByType(...)` |
| ModDevGradle | 2.0.149, 2.0.151 | NeoForge and Forge nodes read `Gradle.plugins` | `ModDevPlugin.java:33` and `LegacyForgeModDevPlugin.java:64` call `project.getGradle().getPlugins().hasPlugin(...)` to skip the repositories applied in settings |

Stonecutter, Fabric Loom, Ploceus, Fletching Table, the Kotlin and Compose compiler plugins, Detekt, the Error Prone plugin, Spotless and the changelog plugin report nothing in `help`, `build` and `polyCheck`.

These parts of polyfrost-gradle read other projects by design, so they still fail with isolated projects on. Run them with `-Dorg.gradle.isolated-projects=false`:

- Any build with `releasePreflight`, which every upload depends on. It reads every upload task in the task graph to tell a live release from a dry run, and Gradle reports any read of the whole task graph from a project.
- `tagRelease`, which runs after every project's upload tasks and checks how they ended.
- Uploads from mod nodes. Their changelog comes from the root project's changelog plugin, and their GitHub upload joins the root's `publishGithub` through the mod-publish plugin's `github { parent(...) }`, which takes a task of another project (mod-publish-plugin 2.2.0 and 2.2.1 have no other way).
- `org.polyfrost.release`, which sets up every project of the build from the root.
- `org.polyfrost.quality` on subprojects of a root without a Polyfrost plugin, because the first of them adds `polyCheck` and the other root tasks to the root project. Apply `org.polyfrost.quality`, `org.polyfrost.release` or `org.polyfrost.mod.root` to the root as well.
