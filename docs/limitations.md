# Known limitations

- In Stonecutter builds, Java formatting never touches imports, comment text or line breaks, and never touches a line that follows a single-line Stonecutter condition. Those parts stay as written.
- Spotless is not part of `check`. It runs through `polyCheck`, `polyCheckSource`, `polyFix` and the pre-commit hook.
- The pre-commit hook checks working-tree files. It passes the staged file names to Spotless, but Spotless reads the files on disk, so unstaged edits to a staged file are checked too.
- Detekt runs on the active node only, and only with Kotlin. Code that only compiles on other nodes is not checked by Detekt.
- Detekt does not load Kotlin compiler plugins. In a mod that uses kotlinx.serialization it cannot resolve the generated `serializer()` functions, and its type-based rules skip the code around them. It only prints "There were N compiler errors found during analysis" with `-Pdetekt.trustCompilation=false`. The Kotlin compiler still checks that code.
- Loom can keep a bad remapped mod in a project's `.gradle/loom-cache/remapped_mods`. If a test fails with a `NoSuchMethodError` or a mixin error that names a `method_1234`-style name and CI passes, delete that folder and build again.
- Compiler errors (javac, Error Prone, kotlinc) do not reach the summary. They show in the build output, and on GitHub Actions through the problem matcher. The `loader.*` rules on NeoForge and Forge nodes also show only in the build output.
- In Stonecutter builds, unused imports are never removed automatically. `org.polyfrost.quality` removes them only on projects outside Stonecutter. Kotlin convention imports are always treated as used.
- The generated `MixinTest` supports Fabric 1.14.4+ and Ornithe 1.8.9 only. Other nodes, including NeoForge and Forge, skip it.
- `prodSmokeTest` runs on Fabric, Ornithe and Forge 1.20.1. On NeoForge nodes it fails with a message that it is not supported.
- NeoForge and Forge skip interface injection entries in `<modid>.ct`. Use a mixin that implements the interface instead.
- Stonecutter prints "should not be a buildable project" for the root, because Spotless applies the `base` plugin there. The build is not affected.
- `api()` must run during evaluation, and the ABI check needs Kotlin.
- The API publication ignores `publishing { maven }`. With `api()`, `publish` and `publishMods` always include the API artifact.
- `validateChangelog` is standalone. Publish tasks depend on `releasePreflight`, which runs the same section check.
- `polyfrostRules` resolves the mixin-lint jar to print a separate mixin-lint group. If it cannot be resolved, the task warns. The mixin-lint rules still show in the quality group, from the copy inside the plugin.
- `.gitattributes` is skipped when adding it would renormalise tracked files. Run `git add --renormalize .` in its own commit first.
- On Forge 1.20.1, mixins written in Kotlin get no refmap entries, so they fail in production. Write mixins in Java.
- On Forge 1.20.1, the `api()` jar is not reobfuscated.
- Polyfrost's reports, `buildAndCollect` and the Maven dry-run folder always use `build/` in the root project directory, even when the root project sets another build directory.

## Isolated projects

Mods turn on Gradle's [isolated projects](https://docs.gradle.org/current/userguide/isolated_projects.html) in `gradle.properties` (see [Setting up a mod](setup.md#gradleproperties)). Every node configures without violations, and so do `build`, `check`, `polyCheck`, `polyFix`, `releasePreflight`, `tagRelease` and the uploads.

`org.polyfrost.release` needs [one line in `settings.gradle.kts`](standalone.md#isolated-projects) with isolated projects on.

`org.polyfrost.quality` still fails with isolated projects on when it is on subprojects of a root without a Polyfrost plugin, because the first of them adds `polyCheck` and the other root tasks to the root project. Apply `org.polyfrost.quality`, `org.polyfrost.release` or `org.polyfrost.mod.root` to the root as well.

### Configure on demand

With isolated projects on, Gradle configures every node for every command and ignores `org.gradle.configureondemand`. `org.gradle.internal.isolated-projects.configure-on-demand=tasks` changes that for tasks. IDE imports still configure everything.

- It is an internal Gradle property, off by default, so a Gradle update can drop or rename it. Builds then configure every node again and still work.
- Only task names with a path benefit, such as `:26.4-fabric:build` or `:printVersions`. For a name without a path, such as `build` or `polyCheck`, Gradle looks for the task in every project.
- `:polyCheck`, `:polyFix` and `:polyCheckSource` fail with it, because they need every node. Leave out the colon.
