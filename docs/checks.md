# Checks

## Check tiers

| Tier | Runs | Wired into | Checks |
|---|---|---|---|
| Source | once, on the root, over the shared `src/` | `polyCheckSource` | `changelogLint`, `changelogRequireEntry`, `spotlessKotlinCheck`, `spotlessJavaCheck`, `polyfrostWildcardImports`, `polyfrostSuppressionReasons`, `polyfrostInlineStonecutter`, `polyfrostUnusedImports`, `polyfrostForgePackages` |
| Node | per node | `polyCheckNode` | `detekt` (with Kotlin), `polyfrostCode`, `validateJsonResources`, `validateMixinConfigs`, `validateMixins`, `validateModJson`, `validateShaders`, `validateLang`, `validateAccessWidener` (Fabric and Ornithe), `validateModEntry` (NeoForge and Forge), `checkIntegrations`, `checkKotlinAbi` (with `api()` and Kotlin) |

Compiling runs Error Prone, mixin-lint, `-Werror` and Kotlin warnings-as-errors. The node checks that read compiled classes depend on compilation, so `polyCheckNode` compiles too.

Each node's `check` (and so `build`) also depends on `detekt`, `polyfrostCode`, the validation tasks, `checkIntegrations` and the root `polyfrostWildcardImports`, `polyfrostSuppressionReasons`, `polyfrostInlineStonecutter` and `polyfrostForgePackages`. Spotless is not part of `check`.

## Local versus CI

| | Locally | CI (`CI=true`) or `-Ppolyfrost.allNodes=true` |
|---|---|---|
| `polyCheck` / `polyFix` nodes | the active node only | every node |
| Source tier | yes | yes |
| Detekt | active node only | every node |

If the active node is not in the node list, `polyCheck` covers every node.

Two more things depend on the environment, and `-Ppolyfrost.allNodes` does not change them:

- The `prodSmokeTest` running-client guard is on locally and off when `CI=true`.
- GitHub annotations and the problem matcher are on only when `GITHUB_ACTIONS=true`.

## Reports

| File | Written by | Content |
|---|---|---|
| `build/polyfrost/summary.txt` | `polyCheckReport` | One line per problem: `path:line: [tool:rule] message -> fix`, then a count. |
| `build/polyfrost/problems/<scope>/<task>.json` | the validation tasks, `changelogLint`, `changelogRequireEntry`, `polyfrostWildcardImports`, `polyfrostSuppressionReasons`, `polyfrostInlineStonecutter`, `polyfrostUnusedImports`, `polyfrostForgePackages`, `polyfrostCode`, `checkIntegrations` | Problem lists the report reads. `<scope>` is `source`, a node name, or a subproject path with `:` written as `.` for the standalone quality plugin. |
| `build/polyfrost/sarif/<scope>/<task>.sarif` | Detekt | Findings the report reads. |
| `build/polyfrost/problem-matcher.json` | `writeProblemMatcher` | GitHub problem matcher for javac, Error Prone and kotlinc output. |
| `build/polyfrost/wildcard-imports.txt` | `polyfrostWildcardImports` | Findings. |
| `build/polyfrost/suppression-reasons.txt` | `polyfrostSuppressionReasons` | Findings. |
| `build/polyfrost/inline-stonecutter.txt` | `polyfrostInlineStonecutter` | Findings. |
| `build/polyfrost/forge-packages.txt` | `polyfrostForgePackages` | Findings. |
| `build/polyfrost/unused-imports.txt` | `polyfrostUnusedImports` | Findings. |
| `versions/<node>/build/reports/polyfrost/code.txt` | `polyfrostCode` | Findings. |
| `versions/<node>/build/reports/polyfrost/validation/<task>.txt` | validation tasks | Findings. |

`polyCheckReport` also picks up Spotless differences from `build/spotless-clean/spotlessKotlin` (rule `format.ktlint`) and `build/spotless-clean/spotlessJava` (rule `format.java`). It only reads the files of the tasks in the current build, so a problem that a check found in an earlier build does not count unless that check runs (or is up to date) again. It is up to date when those files did not change and its last run found no problems. On GitHub Actions it prints each problem as an `::error` or `::warning` annotation.

## Quality

Error Prone runs on the Java compile task of every source set (`compileJava`, `compileTestJava` and the rest), which is the Error Prone Gradle plugin's default. A `JavaCompile` task that belongs to no source set does not run it. Each node compiles with `--release <node Java>`. The compiler is the JDK running Gradle when that is Java 21 or newer and at least the node's Java, and an Adoptium JDK 25 toolchain otherwise. So Error Prone and mixin-lint also run on 1.20.1, which targets Java 17, while the game and tests still run on Java 17.

- Default checks stay on. These are added as ERROR: `UnnecessarilyFullyQualified`, `MissingOverride`, `UnusedVariable`, `UnusedMethod`, `ReferenceEquality`, `DefaultCharset`, `StringCaseLocaleUsage`, `NullAway`.
- `DoNotCallSuggester` is off. Static `@Accessor` and `@Invoker` stubs in mixin interfaces must throw, and `@DoNotCall` would break every caller. `lint { warn("DoNotCallSuggester") }` turns it back on.
- Mixin handler annotations are exempt from `UnusedMethod` and from unused-parameter checks: `@Inject`, `@ModifyArg`, `@ModifyArgs`, `@ModifyConstant`, `@ModifyVariable`, `@Redirect`, `@Overwrite` and the MixinExtras injectors. So are OneConfig's command `@Handler`, event `@Subscribe` and config `@Button` methods, which OneConfig calls through reflection. Nested `@Command` subcommand classes still trip `UnusedNestedClass`, which has no exemption option; suppress it on the class.
- `UnusedVariable` leaves out `@Shadow` fields that a mixin only writes, because the target class reads them. A `@Shadow` field the mixin does not use at all is still reported. mixin-lint's `MixinUnusedVariable` runs the check for this, so the compiler arguments turn off the original. In `lint { ... }` and `@SuppressWarnings` it is still called `UnusedVariable`.
- [NullAway](https://github.com/uber/NullAway) checks the Java code in the build's group (`org.polyfrost` by default) and `mod.group`. There, a type without `@Nullable` is non-null. Mark the ones that can be null with `org.jspecify.annotations.Nullable`, which the plugin adds as `compileOnly`. For everything else it goes by the annotations in the class files:
  - Kotlin code, whose compiler writes them for every public declaration. Generic arguments such as `List<String?>` are not covered.
  - Minecraft 1.21.11 and newer, whose packages are `@NullMarked`. On 1.21.1 only method parameters and returns with an annotation count. 1.8.9 has none, so nothing from Minecraft is reported there.
  - Libraries that annotate their code.
- NullAway skips `@Shadow` fields and generated code. A `@Unique` field that an injector sets later needs `@Nullable`.
- `PreferKotlin` (a mixin-lint check) fails on every top-level Java class that is not a mixin, does not extend one of Mixin's own types (a mixin config plugin, for example) and is not generated. A class that has to be Java gets `@SuppressWarnings("PreferKotlin")` with a comment that says why. `lint { javaPackages("net.minecraftforge") }` allows a whole package, such as a Java API that other mods link against.
- `KotlinObjectAccess` (a mixin-lint check) fails when Java goes through `INSTANCE` or `Companion` although the member is static already, or belongs to this build and could get `@JvmStatic`. Members that override something can't be static, and those of other mods and libraries can't be changed here, so they are left alone.
- `mixin-lint` is on the `errorprone` path and `annotations` is `compileOnly`. The plugin passes `-XepOpt:Polyfrost:ModId=<mod.id>`, `-XepOpt:Polyfrost:McVersion=<mc>`, `-XepOpt:Polyfrost:Loader=<loader>`, `-XepOpt:Polyfrost:NoMixinPackages=<packages>`, `-XepOpt:Polyfrost:AllowMixinPackages=<packages>` when `allowMixinPackages` is set, and `-XepOpt:Polyfrost:JavaPackages=<packages>` when `javaPackages` is set.
- Warnings in generated code are off.
- `lint { error/warn/disable }` become `-Xep:<check>:<ERROR|WARN|OFF>`. A check listed under two of them fails the build.
- `-Ppolyfrost.lint.warnOnly=true` adds `-XepAllErrorsAsWarnings`, drops `-Werror` and Kotlin warnings-as-errors, and lets Detekt and the import checks pass with findings.

javac gets `-Xlint:all`, `-Xmaxerrs 100000` and `-Xmaxwarns 100000` (so one compile reports every finding instead of the first 100), and, unless turned off, `-Werror` (rule `quality.javac-werror`). This also makes Mixin annotation processor warnings errors. Two lint categories are off everywhere:

| Flag | Why |
|---|---|
| `-Xlint:-classfile` | It only reports problems in other people's class files: the remapped 1.8.9 jar's Java 6 classes with `MethodParameters` attributes, and log4j and JOML jars on modern nodes. Nothing in the mod can fix them. |
| `-Xlint:-processing` | javac's note that no processor claimed some annotations. Mixin's processor never claims annotations it doesn't use. Mixin's own warnings still go through `-Werror`. |

On mod nodes, kotlinc also gets `-Xno-param-assertions`, `-Xno-call-assertions` and `-Xno-receiver-assertions`. Without them it adds an `Intrinsics` call for every non-null parameter of a public function and for every Java call result used as non-null.

kotlinc gets `allWarningsAsErrors` (unless turned off, rule `quality.kotlinc-werror`), `extraWarnings`, `progressiveMode` and `-Xrender-internal-diagnostic-names`. Version-dependent exemptions:

| Nodes | Flag | Why |
|---|---|---|
| `> 1.8.9` | `-Xwarning-level=USELESS_ELVIS:disabled` | Modern jars mark fields like `Minecraft.options` non-null; 1.8.9 has platform types, so shared null fallbacks warn only on modern nodes. |
| `> 1.8.9` | `-Xwarning-level=SENSELESS_COMPARISON:disabled` | Same cause, for shared null checks. |
| `> 1.8.9` | `-Xwarning-level=UNNECESSARY_SAFE_CALL:disabled` | Same cause, for shared safe calls. |

Detekt is applied with Kotlin (rule `quality.detekt`). It is the fork [daetekt](https://github.com/Daetached/daetekt), which runs the same rules several times faster.

- It builds on the default config, plus the curated `plugin/src/main/resources/org/polyfrost/gradle/quality/detekt.yml`. Potential-bugs, standard-library, performance, exceptions and coroutines are on. `ForbiddenMethodCall` covers `println`, `print` and `printStackTrace`, `ForbiddenMethodCall/jupiter` the JUnit assertions that also exist as Kotlin functions, such as `Assertions.assertThrows`, and `UnnecessaryFullyQualifiedName` and `LateinitUsage` are on. All of them are ERROR. `ForbiddenMethodCall`, `InjectDispatcher`, `NotImplementedDeclaration`, `HasPlatformType`, `LateinitUsage` and `LargeClass` skip `src/test` and `src/testFixtures`.
- Rules turned off because they flag normal mod code far more often than bugs: `MaxLineLength` (the formatters set no line limit), `MagicNumber` (render, colour and key-code math), `ReturnCount` and `LoopWithTooManyJumpStatements` (guard clauses), `SpreadOperator`, `PropertyUsedBeforeDeclaration` (Detekt's default; reads before initialisation are already compile errors), `NullableToStringCall`, `DoubleMutabilityForCollection`, `MatchingDeclarationName` (renaming a file changes its `XKt` facade class), and the Compose rules `CompositionLocalAllowlist`, `MissingNonRestartableComposable` and `UnnecessaryLaunchedEffect`.
- Tuned: complexity limits are raised (`CyclomaticComplexMethod` 40, `LongMethod` 150, `LongParameterList` 12 and 14, `LargeClass` 1500, `ComplexCondition` 8, `NestedBlockDepth` 8, `ThrowsCount` 4), and Composable functions are skipped by `CyclomaticComplexMethod`, `LongMethod`, `LongParameterList` and `FunctionNaming`. `TooGenericExceptionCaught` allows `Throwable`, `Exception` and `RuntimeException`, because mods must catch failures from other mods' code, optional-mod reflection and render callbacks. `@Deprecated` declarations are skipped by `UnusedParameter`, `FunctionOnlyReturningConstant` and the Compose signature rules, since compat shims can't change. `UnusedPrivateFunction` skips methods with OneConfig's `@Button`, `@Handler` or `@Subscribe`. `VarCouldBeVal` skips fields with OneConfig option annotations (`@Switch`, `@Slider`, `@Text` and the rest), which OneConfig writes through reflection, and the Compose `ModifierMissing` rule accepts PolyCompose's `PolyModifier`. Overridden empty functions and `Void` in generics are allowed, and private constants may use PascalCase.
- `config/detekt/detekt.yml` in the mod is layered on top. `config/detekt/baseline.xml` is used when it exists.
- With the Compose compiler plugin, `io.nlopez.compose.rules:detekt` is added.
- Type-resolved Detekt runs only on the active node locally, because it is the heaviest check in the build. On CI or with `-Ppolyfrost.allNodes=true` it runs on every node, so code that only one Minecraft version compiles is checked too. Nodes other than the active one turn off `EmptyFunctionBlock`, `FunctionOnlyReturningConstant`, `UnusedParameter`, `UnusedPrivateClass`, `UnusedPrivateFunction`, `UnusedPrivateProperty`, `UnusedVariable` and `VarCouldBeVal`, because version stubs trip them on every node that lacks the feature. The active node still runs them. The plain `detekt` source-only task and the per-source-set source-only tasks are turned off, and `detekt` becomes the entry point for the type-resolved tasks. The task for the generated smoke mod source set is turned off too, and KSP output (`build/generated/ksp/`) is left out of every Detekt task.

Imports:

- `polyfrostWildcardImports` (rule `quality.wildcard-import`) is line-based. It also catches wildcard imports inside Stonecutter comments.
- `polyfrostSuppressionReasons` (rule `quality.suppression-reason`) fails on every `@SuppressWarnings` and `@Suppress` (with any use-site target, such as `@file:Suppress`) without a comment on the line directly above it or on the annotation's own lines, such as at the end of its line. Doc comments, empty comments and Stonecutter comments do not count. It reads `src/`, code that Stonecutter has commented out for other versions, the project's `*.gradle.kts` files, `gradle/**/*.gradle.kts` and `buildSrc`. Before adding a comment, check whether the code can change so the suppression is not needed.
- `polyfrostInlineStonecutter` (rule `quality.inline-stonecutter`) fails on every Stonecutter comment that shares a line with code, such as `foo(/*? if >= 1.21 {*/a/*?}*/)`, also in code that is commented out for other versions. Put a replacement on the line above instead, such as `//~ if >= 1.21 'b' -> 'a'`, or split the code into a condition over several lines.
- `polyfrostUnusedImports` (rule `quality.unused-import`) intersects the per-node reports. It fails only on imports unused on every node that compiles the file. Javadoc and KDoc references count as uses. Kotlin ignores convention imports (`getValue`, `setValue`, `provideDelegate`, `invoke`, operators, `componentN`, `iterator`, `contains`, `compareTo` and similar) and handles `as` aliases. Imports are never deleted automatically.

Compiled code:

`polyfrostCode` reads the compiled Java and Kotlin classes of every source set but the tests, on the node's own Minecraft version. Turn a finding off with `@Suppress("<rule>")` or `@SuppressWarnings("<rule>")` on the declaration or, in Kotlin, the file. As everywhere, the suppression needs a comment that says why.

- `RawGraphicsCall` fails on a direct OpenGL or Vulkan call when Minecraft's own renderer (`com.mojang.blaze3d` or `com.mojang.renderpearl`) makes the same call on that version, since it then has an equivalent. These are allowed:
  - Calls that Minecraft never makes itself, such as compute shaders, and everything on 1.8.9, which has neither package.
  - `glEnable`, `glDisable`, and `glIsEnabled` with a capability that `GlStateManager` does not track, or with one that is not a constant.
  - Vulkan calls that only manage Minecraft's own objects, such as barriers, queues, and semaphores.
  - Mixins into Minecraft's renderer itself.
- `RawInputConstant` fails on a constant of `GLFW`, `SDLScancode`, `SDLKeycode`, or `SDLMouse` when `InputConstants` has a constant of the same kind and value on that version, and names it. Constants without one, such as cursor shapes, are allowed.
- `NonDaemonThread` fails on threads that are not daemons:
  - `Thread`, its subclasses, `Thread.ofPlatform()`, and Kotlin's `thread()`
  - Executors, thread pools, and Netty event loops without a `ThreadFactory`
  - `Timer`, `timer()`, and `fixedRateTimer()`
  - `HttpServer.start()`, whose own thread is a daemon only when `start()` runs on one

  Shutdown hooks, virtual threads, and helpers whose threads are daemons already, such as `ForkJoinPool`, `HttpClient`, and coroutines, are allowed.

Forge packages:

- `polyfrostForgePackages` (rule `core.forge-packages`) runs when `replacements { forgePackages() }` is on and the build has a Forge node. It fails on `net.minecraftforge` names and `MinecraftForge.EVENT_BUS` in the shared sources, because Stonecutter writes them from the NeoForge names on Forge nodes. It finds nothing while a Forge node is active.

## Validation

| Rule | Checks |
|---|---|
| `validation.mixin-config-required` | `"required": true` in the sources (see [Mixin failures](#mixin-failures)). |
| `validation.mixin-default-require` | `"injectors": { "defaultRequire": 1 }` or higher in the sources. |
| `validation.mixin-compatibility-level` | `compatibilityLevel` is `JAVA_<n>` for the node. Write `"${java}"` and the plugin expands it. |
| `validation.mixin-min-version` | `"minVersion": "0.8"`. |
| `validation.mixin-unlisted` | Every `@Mixin` class (found with ASM) is in `mixins`, `client` or `server` of a loaded config: one that `fabric.mod.json` lists, or a resource with a `package` key whose path the compiled code names as a string, such as for `Mixins.addConfiguration`. A mixin in the package of a config with a `plugin` is skipped when the compiled code names that mixin as a string (relative to the package), because the plugin's `getMixins()` adds it. A plugin that only filters with `shouldApplyMixin` gets no exemption. |
| `validation.mixin-listed` | No mixin config in the root `src/main/resources` lists classes under `mixins`, `client` or `server`, since Fletching Table fills them in. |
| `validation.mixin-missing-class` | Every listed class exists on that node. |
| `validation.mixin-initialiser` | Mixin copies every field initialiser of a mixin into the target. Replays Mixin's line-number search on the compiled constructor, which leaves out every initialiser but the last when the last one calls a method on a later line than its first (usually its annotation's line). |
| `validation.mixin-target` | Every injector finds its `method`, and at least one of its `@At` targets with that `ordinal` and `opcode`, in the classes the node compiles against. This covers what `MixinTest` can't: injectors with `require = 0`, mixins into mods that are only `modCompileOnly`, and NeoForge and Forge nodes. Set `expect = 0` on an injector that may match nothing. See [Mixin targets](#mixin-targets) for what it skips. |
| `validation.mixin-ambiguous-target` | An injector that names a method without a descriptor means the only method with that name. Mixin injects into the first one in the class file and says nothing about the rest. Overloads that call that first one are fine. Add the descriptor, or `*` after the name for all of them. |
| `validation.access-widener` | Loom's `validateAccessWidener`. Fabric and Ornithe only. |
| `validation.mod-json-fields` | `schemaVersion` 1, `id`, `version`, `name`, `environment`, and `depends` on `minecraft` and `fabricloader`. |
| `validation.mod-json-kotlin` | With the Kotlin plugin on Fabric or Ornithe, `depends` has `fabric-language-kotlin` or OneConfig, which brings it. Without one, players have no Kotlin library and the game crashes. |
| `validation.mod-json-entrypoint` | Entrypoint classes exist in the compiled output. Fabric and Ornithe only. |
| `validation.mod-json-file` | Mixin configs, icon and access widener exist. |
| `validation.mod-json-dependency-bound` | `depends` lower bounds for `oneconfig`, `fabricloader` and `polycompose` are at least the compiled-against versions. `fabric-api` can stay `"*"`: a higher minimum would keep the game from starting for players with an older Fabric API that works. |
| `validation.mod-json-advertised-version` | `depends.minecraft` allows every version in `mod.mc_releases`, the ones the jar is uploaded for. |
| `validation.mod-json-loader` | `modJson { onlyOn(...) }` names `fabric`, `ornithe`, `neoforge` or `forge`. |
| `validation.mod-entry` | On NeoForge and Forge, a class is annotated `@Mod("<modid>")` for that loader. |
| `validation.shader-version` | The first line of every processed `.vsh`, `.fsh`, or other shader stage starts with `#version `. Before 26.3, Minecraft puts its `#define` lines right after the first line. Includes (`.glsl`) are skipped. |
| `validation.shader-location` | On 26.3 and newer, every shader input and output has a `layout(location = ...)`, as the OIT render passes and Vulkan need. Without one, the shader does not compile. A shader that neither the node's code nor its JSON names is skipped, such as one for older versions. |
| `validation.lang-missing-key` | Strings in compiled classes that start with `<modid>.` exist in `en_us.json`. A string written as the property name, the first argument, of `System.getProperty`, `setProperty`, `clearProperty`, `Boolean.getBoolean`, `Integer.getInteger` or `Long.getLong` is skipped. That includes calls with a second argument, such as `getProperty(key, "x")`, `setProperty(key, value)` or `Integer.getInteger(key, 5)`, as long as the second argument is a literal, `null`, a local variable or a static field. A name stored in a variable first, or a longer expression as the second argument, still gets checked. The keys in `lint { ignoreLangKeys(...) }` are skipped too. ERROR. |
| `validation.lang-unused-key` | Keys in `en_us.json` that no class or JSON resource uses. WARNING. |
| `validation.lang-duplicate-key` | A key defined twice in one lang file. ERROR. |
| `validation.lang-unknown-locale-key` | Keys in other locales missing from `en_us.json`. WARNING. |
| `validation.json-syntax` | Every processed `.json` and `.mcmeta` is strict JSON. Mixin configs may also have `//`, `/* */` and `#` comments, because Mixin reads them leniently; the mixin config checks read through them. |

Every validation rule is ERROR unless the table says otherwise.

NeoForge and Forge nodes add three rules of their own. They are reported in the build output while the node is set up, so they do not reach the summary.

| Rule | Checks |
|---|---|
| `loader.mods-toml` | `fabric.mod.json` has an `id`, `version` and `license`, and every `depends` range has a Maven form. ERROR. |
| `loader.kotlin-for-forge` | A Kotlin mod has a Kotlin for Forge version for the node. ERROR. |
| `loader.access-transformer` | Class tweaker entries with no access transformer form, such as interface injection. WARNING. |

### Mixin targets

`validateMixins` reads the target classes from the compile classpath without starting the game. It skips what it can't tell:

- Targets that are not on the classpath. Add the mod as `modCompileOnly` to have its mixins checked.
- A mixin with several targets, unless the injector misses in all of them.
- Methods that another mod's mixin adds, going by a `$` or `_` in the name, and a missing method in Minecraft when the injector is required, since `MixinTest` fails on that. An optional injector into an added method with a plain name needs `expect = 0`.
- Regular expressions, dynamic selectors, lambda selectors (`->`), `@Expression`, slices, `@Local` and handler signatures.

## Formatting

- Spotless runs on the root over `src/**/*.kt` with ktlint `1.8.0` in the `intellij_idea` style, 4 spaces, no line length limit (rule `format.ktlint`). Import ordering, unused-import removal, wildcard imports, every comment rule but `kdoc`, most rules that move code to another line (as in the Eclipse settings), and naming rules that would rename API are off. The full list is in `KtlintSettings.kt`. ktlint never moves an operator, `:`, or `{` past a Stonecutter comment, or to or from a line that one applies to. `mixed-condition-operators` (parentheses around `&&` next to `||`), `class-naming`, `backing-property-naming`, and `kdoc` can only be fixed by hand. `format { ratchetFrom }` limits the check to changed files.
- Every annotation of a Kotlin class, function, property, or type alias goes on its own line. Annotations on parameters, types, expressions, and property accessors stay where they are, and so does a line that a Stonecutter comment applies to.
- In Kotlin and Java, there is at most one blank line in a row, and none at the start or end of a class, function, or code block. An annotated declaration has a blank line before it unless it is the first one: in Kotlin everywhere, in Java for class members. A Stonecutter condition neither starts nor ends with one either, so those blank lines are left out there. A comment above a declaration does not need a blank line before it.
- In Kotlin and Java, the items of a list in brackets are all on one line or one per line: parameters, arguments, array and annotation values, and enum constants. Fixing a mixed list puts each on its own line. A list stays as it is when the fix would split a line that a Stonecutter comment applies to.
  - When the closing bracket is on a line of its own, the last item gets a trailing comma: in Kotlin lists, and in Java arrays, annotation arrays, and enums. Enums whose constants end with `;` don't get one, and neither does a list with a Stonecutter condition after its last item.
  - Give rows that belong together, such as coordinates, a call each: `point(x, y, z),`. A Kotlin `inline fun` keeps that free at runtime.
  - For other tables, put `// spotless:off` above and `// spotless:on` below. Nothing between them is formatted.
- Spotless also formats `src/**/*.java` with the Eclipse formatter (rule `format.java`). The settings are in `JavaFormat.kt`: 4 spaces, no line wrapping and no line joining (a closing `)`, an `else` statement, a wrapped assignment or ternary, and a one-line body stay where they are; a lambda body wrapped after `->` is still joined), annotations on their own line, comment and Javadoc text left as it is, imports never touched. A `//` comment at an indent that is not a multiple of 4 moves to the indent of the next line. The line after a line-scoped Stonecutter comment (one with `//?`, `//$` or `//~` that neither ends with `{` nor is a closing `//?}`) stays one line, so Stonecutter keeps applying to the same code: when it holds an annotation, or it or the line after it starts with `,` or `;`, it is fenced off from inside the line, so Eclipse still indents it. A commented-out line after such a comment, and a line with an inline marker (`/*?`, `/*$` or `/*~`) together with the line after it, are fenced off as they are. Trailing whitespace is trimmed and files end with a newline.
- After ktlint and the Eclipse formatter, the markers of each closed Stonecutter condition (`//? if ... {` to `//?}`), the code that a marker ending in `{` comments out, and the commented-out line after a `//?} else` move to the indent of the first enabled code line in the condition (or of the opening marker when every branch is commented out). So a branch that opens a method header or an annotation argument does not push the other branches into the body. Commented-out code moves as a whole, unless only its first line was deeper than the rest; then only that line moves. A line-scoped comment takes the indent of the line it applies to.
- `org.polyfrost.quality` on a project outside Stonecutter goes further, because no import line can sit inside a Stonecutter condition there. Spotless removes unused Java imports and sorts the rest: other imports, then `java` and `javax`, then static imports. ktlint's `import-ordering` and `no-unused-imports` are on, with the `intellij_idea` layout `*,java.**,javax.**,kotlin.**,^`, and ktlint also checks the project's own `*.kts` files. On a Stonecutter controller it formats like the mod root and leaves imports alone. See [Standalone](standalone.md).
- `.editorconfig` is generated: every Gradle run and IDE sync writes it again when it is missing or differs. Put it in `.gitignore` and do not edit it by hand. It sets UTF-8, 4 spaces and a final newline, keeps trailing whitespace in `*.md`, and repeats the ktlint settings under `[*.{kt,kts}]`. Do not edit it by hand.
- `.gitattributes` is written by `syncGitattributes` as `* text=auto`, `/gradlew text eol=lf` and `*.bat text eol=crlf` (rule `format.gitattributes`, WARNING). It is skipped when any tracked file is stored with CRLF or mixed endings, or when `gradlew` or a `.bat` would change. An existing custom file is never replaced.
- Pre-commit hook: `installGitHooks` adds one line to the repo's `pre-commit` hook. The line runs `./gradlew --console=plain -q polyPreCommit` with the staged Kotlin and Java files under `src/`, and stops the commit if it fails. `polyPreCommit` runs `changelogLint` and Spotless on those files. Running `installGitHooks` again updates that line.
  - With no hook yet, it writes a new one.
  - A shell hook keeps its contents, and the line goes in right after the shebang.
  - A hook in another language, or a symlink, moves to `pre-commit.chained`. The new hook runs the line, then hands over to it.
  - A `core.hooksPath` from the repo's own config (husky, for example) is honoured. One from your global or system config is shared by every repo, so the hook goes into the repo's `.git/hooks` instead, with a warning: git only runs it if the shared folder's `pre-commit` chains to it.
  - It works from a Gradle root inside a subfolder of the git repo, and from linked worktrees. It needs git 2.31 or newer.

## Tests

Every `Test` task logs full stack traces. At most two test tasks run at the same time across the whole build. JUnit Jupiter is on `testImplementation` on every node.

### MixinTest

Rule `test.mixin-test`. Each node generates a `MixinTest` and a `TestBootstrap` into `build/generated/polyfrost/mixinTest`. The test bootstraps Minecraft, turns off `REFMAP_REMAP` and calls `MixinEnvironment.audit()`, so a mixin that targets a missing class or method fails `test`. A mod's own tests that need Minecraft bootstrapped should call `org.polyfrost.gradle.test.TestBootstrap.run()` too. It runs once per JVM, so OSL's entrypoints and `Bootstrap` don't run twice.

- Ornithe 1.8.9 uses the OSL entrypoints bootstrap and gets a `log4j2.xml` stub.
- Fabric 1.14.4 and newer uses the Mojang-mapped bootstrap.
- NeoForge and Forge nodes skip it (rule `test.unsupported-loader`).
- `fabric-loader-junit` is added to `testImplementation` on Fabric and Ornithe.
- Turn it off per node with `polyfrost { tests { mixinTest = false } }`.

The four config rules cover every mixin config in the root of `src/main/resources`, also one that only code loads. List a config whose mixins may not apply in `modJson { optionalMixins(...) }`.

### Mixin failures

A mixin or injector that doesn't apply fails in development and carries on for players:

- The mixin configs in the sources are strict: `"required": true` and `injectors.defaultRequire` 1. Dev runs, the generated `MixinTest` and `prodSmokeTest` stop on the first mixin or injector that doesn't apply.
- The released jar gets `"required": false` and `injectors.defaultRequire` 0 when the `jar` task packs it, so a clash with another mod costs one feature instead of the game. An injector that sets its own `require` keeps it.
- Mixin logs a mixin that fails to apply as a warning. It says nothing about a single injector that matched nothing.

### prodSmokeTest

Rule `test.prod-smoke`. On Fabric and Ornithe this runs Loom's production client run with a copy of the released jar whose mixins are required again (`polyfrostStrictModJar`) and a generated smoke mod (`polyfrost-smoke`). The smoke mod audits every mixin after Minecraft starts, then exits with 0 or 1.

On Forge 1.20.1 it installs the real Forge client with the official installer into `<gradle user home>/caches/polyfrost/forge-client/<mc>-<forge>`, then launches it the way the Minecraft launcher does, on the node's Java version with `-Xmx2G`. The mods folder gets the same strict copy of the reobfuscated jar, a Forge smoke mod (`polyfrost_smoke`) and the published jars of the mod's runtime mods, such as Kotlin for Forge. When the title screen opens, the smoke mod checks that the mod is loaded, audits every mixin, then exits. The task passes only on exit code 0 with the smoke mod's success line, so a mod that closes the game early fails it. Forge's mod loading error screen also fails it.

On NeoForge the task exists but fails with a message that it is not supported (rule `test.unsupported-loader`).

- Run it as `./gradlew :<node>:prodSmokeTest`. It is not part of `check`.
- The game folder is `versions/<node>/build/polyfrost/prodSmokeTest/run`.
- Mods from `modImplementation`, `modApi`, `modRuntimeOnly` and `modLocalRuntime` (except Fabric Loader) are added as published. On Fabric and Ornithe their dependencies come too, so the mods they require (e.g. OneConfig's Fabric Language Kotlin and PolyCompose) are there, and plain libraries get a generated `fabric.mod.json`, as `include` gives them in a release jar. On Forge they come without their dependencies. Add other runtime-only mods with `productionRuntimeMods(...)`.
- Ornithe uses a custom run task with the Calamus intermediary gen2 mappings.
- Locally it refuses to start while another game client is running. Close it or pass `-Ppolyfrost.smoke.force=true`.
- On Linux CI, install xvfb first. Forge runs itself under `xvfb-run` when there is no display.
