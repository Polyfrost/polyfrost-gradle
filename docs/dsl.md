# DSL reference

## Settings: `polyfrost { }` in settings.gradle.kts

| Member | Type | Default | Meaning |
|---|---|---|---|
| `loaders(vararg ids: String)` | function | `ornithe`, `fabric` | The loaders to build: any of `fabric`, `ornithe`, `neoforge` and `forge`. An unknown ID fails. |
| `minecraft(vararg versions: String)` | function | 1.8.9, 1.21.1, 1.21.11, 26.1, 26.2, 26.3, 26.4 | The Minecraft versions to build. |
| `exclude(vararg nodes: String)` | function | none | Drops nodes from the generated list. |
| `versions(vararg nodes: String)` | function | standard list | Sets the nodes. The Minecraft version is the node name minus the loader suffix. |
| `versions(nodes: Map<String, String>)` | function | standard list | Sets nodes with an explicit Minecraft version per node, e.g. `mapOf("26.3-fabric" to "26.3")`. |
| `versions` | `MapProperty<String, String>` | standard list | Node name to Minecraft version. |
| `vcsVersion` | `Property<String>` | newest Fabric node | The node Stonecutter treats as the version in git. Must be one of the nodes. Without a Fabric node it is the last node. |

`minecraft`, `loaders` and `excluded` are also public as properties. The standard list pairs every version in `minecraft` with every loader in `loaders` that builds it, minus the `exclude` nodes:

- Ornithe builds 1.8.9 only, and Fabric builds every other version.
- NeoForge builds the versions the plugin's catalog has `deps.neoforge` for, which is only 1.21.1.
- Forge builds 1.20.1 only. 1.20.1 is not in the default `minecraft` list, so a Forge node needs `minecraft(...)` with 1.20.1 in it, or `versions(...)`.

These fail with a message that says how to fix them:

- an empty node list
- a node name that does not end in a loader, like `1.21.11` instead of `1.21.11-fabric`
- a NeoForge or Forge node on 1.8.9, or a Forge node on any version other than 1.20.1
- a `vcsVersion` outside the list
- no `mod.name` in `stonecutter.properties.toml`
- `loomx.loom_version` set anywhere

## Root: `polyfrost { }` in stonecutter.gradle.kts

| Block | Member | Default | Meaning |
|---|---|---|---|
| `replacements { }` | `legacyNames()` | off | On Ornithe nodes, swaps `com.mojang.blaze3d.platform.InputConstants` for OneConfig's 1.8.9 stand-in. Minecraft's own classes get their modern names from the shared Feather overrides instead. |
| `replacements { }` | `classTweakerNamed()` | off | Below 26.1, replaces `classTweaker v1 official` with `classTweaker v1 named`. |
| `replacements { }` | `forgePackages(enabled = true)` | on | On Forge nodes, rewrites NeoForge packages to Forge ones. `forgePackages(false)` turns it off. While it is on and the mod has a Forge node, the root task `polyfrostForgePackages` fails on Forge names in `src/`. See [Nodes and loaders](loaders.md). |
| `replacements { }` | `forgePackages` | `true` | The same switch, as a `Property<Boolean>`. |
| `replacements { }` | `sets` | empty | The selected sets (`legacyNames`, `classTweakerNamed`), as a `SetProperty<String>`. |
| `release { }` | `push` | `true` | Whether `tagRelease` pushes the tag to `origin`. |
| `format { }` | `ratchetFrom` | unset | Git ref for Spotless `ratchetFrom`. Unset means every file is checked. Setting it makes Gradle rebuild the configuration cache after every commit. |

## Node: `polyfrost { }` in build.gradle.kts

| Member | Default | Meaning |
|---|---|---|
| `oneconfig(vararg modules)` | off | Adds `org.polyfrost.oneconfig:<mc>-<loader>` as `modImplementation` and each module as `implementation` at `deps.oneconfig`. On NeoForge and Forge, the bundle is `implementation` and the modules are `compileOnly`. `oneconfig()` with no modules still adds the bundle. Without a call there is no OneConfig. |
| `fabricApi` | `true` | Adds Fabric API at `deps.fabric_api`. Ignored on Ornithe, NeoForge and Forge. |
| `mixinConstraints()` | off | Bundles Moulberry's [MixinConstraints](https://github.com/Moulberry/MixinConstraints) at `deps.mixinconstraints` (`implementation` plus `include`, or `jarJar` on NeoForge and Forge), with its license. `@IfModLoaded`, `@IfModAbsent`, `@IfMinecraftVersion` and `@IfDevEnvironment` on mixin classes or members then decide whether they apply, without a mixin plugin of your own. A mod with its own plugin extends `PolyfrostConstraintsPlugin`, see [The shared mixin plugin](configures.md#the-shared-mixin-plugin). |
| `javaSource` | unset | Java language level for javac. Unset, javac compiles with `--release` at the Java version of the node's Minecraft version. Set lower than that, javac gets `-source <javaSource> -target <node Java>` instead and compiles against the node's JDK through `--system`, still on the JDK 21+ compiler that Error Prone and mixin-lint need. Class files keep the node's Java version either way. |
| `jarName` | `{id}` | Base name of the jar and sources jar. |
| `jarVersion` | `{version}+{mc}`, or `{version}+{mc}-{loaderId}` on NeoForge and Forge | Version part of the jar names and the project version. `{version}` here is the build version, so beta builds keep their `-beta` suffix. |
| `jarLicense` | `true` | Copies the root `LICENSE`, `LICENSE.md` or `LICENSE.txt` into the jar as `LICENSE_<mod.id>`. |
| `classTweaker` | `<mod.id>.ct` | File name of the class tweaker in `src/main/resources`. Stonecutter processes it and Loom uses it as the access widener. Point `accessWidener` in `fabric.mod.json` at the same file; `validateModJson` fails when the file it names is missing. Only Fabric and Ornithe nodes read it: NeoForge and Forge nodes always convert `<mod.id>.ct`, and fail when this names another file. |
| `buildInfo` | `true` | Writes `<mod.id>-build.properties` into the jar. See [Beta builds](releasing.md#beta-builds). |
| `api()` | off | Sets up the `src/api` source set. See [API and integrations](api.md). |
| `integration(modid, optional = false, group = null, modrinth = modid)` | none | Compiles against another mod's API and runs with that mod in dev. See [API and integrations](api.md). |
| `modJson { }` | empty | Loader-conditional `fabric.mod.json` entries and extra expand properties. |
| `publishing { }` | see below | Modrinth, CurseForge, GitHub and Maven publishing. |
| `lint { }` | see below | Error Prone severities and warnings-as-errors switches. |
| `tests { }` | see below | Generated tests. |
| `prop(key)` / `propOrNull(key)` | none | Reads a value for this node the same way the plugin does. In `stonecutter.properties.toml` it tries the `["<node>"]` table, then the `["<minecraft version>"]` table, then the loader table (`[fabric]`, `[ornithe]`, `[neoforge]` or `[forge]`), then Stonecutter's own property lookup for the node, then the top level of the file. Only when all of those miss does it read the plugin's catalog, in the same table order and then the catalog's top level. `prop` fails with the key and node name when there is no value. Use it for the mod's own `deps.*` keys. |

Projects with `org.polyfrost.quality` or `org.polyfrost.release` instead get a smaller `polyfrost { modId; lint { }; release { push }; format { ratchetFrom } }` block. See [Quality and release without the mod plugin](standalone.md).

Plain properties (`oneconfigEnabled`, `oneconfigModules`, `apiEnabled`, `integrations`) are public too, but use the functions. Setting `apiEnabled` directly fails with rule `api.direct-flag`.

`modJson { }`:

| Member | Meaning |
|---|---|
| `onlyOn(loader) { ... }` | Entries that exist only on `fabric`, `ornithe`, `neoforge` or `forge` nodes. Any other loader name fails with rule `validation.mod-json-loader`. |
| `onlyOn { mixin(vararg configs) }` | Adds the mixin configs to `fabric.mod.json` on that loader. Other loaders drop them from `mixins` and exclude the files from the jar. |
| `onlyOn { depends(modid, version = "*") }` | Adds the `depends` entry on that loader and removes it on the others. |
| `onlyOn { entrypoint(name, value, adapter = null) }` | Adds the class to the `name` entrypoint on that loader and removes it on the others. With an `adapter`, the entry is written as `{ "adapter": ..., "value": ... }`. |
| `onlyOn { field(vararg paths) }` | Keeps these `fabric.mod.json` fields on that loader and removes them on the others. A path is dot-separated, like `custom.modmenu`, and an object left empty by the removal is removed too. A path can't contain or sit inside another loader's `field` path, or equal, contain or sit inside a `mixin`, `depends`, `entrypoint` or `accessWidener` entry of another loader; the build fails and names both. The same path on several loaders is fine. |
| `onlyOn { accessWidener() }` | Keeps the access widener on that loader. Other loaders drop the `accessWidener` field and skip Loom's access widener. |
| `property(name, value)` | Adds `${name}` to the properties `processResources` expands in `fabric.mod.json`. |
| `optionalMixins(vararg configs)` | Lets these mixin configs be optional: `"required": false` and `injectors.defaultRequire` 0 pass `validateMixinConfigs`. Use it only for configs whose mixins may not apply, such as compatibility mixins for other mods. |

```kotlin
polyfrost {
    modJson {
        onlyOn("ornithe") {
            mixin("mixins.polysprint.soundfix.json")
            depends("osl")
        }
    }
}
```

`publishing { }`:

| Member | Default | Meaning |
|---|---|---|
| `modrinth { requires(vararg); optional(vararg) }` | none | Extra Modrinth dependency slugs. |
| `curseforge { requires(vararg); optional(vararg) }` | none | Extra CurseForge dependency slugs. |
| `maven` | `false` | Publishes `<mod.group>:<artifact ID>:<version>` (mod jar plus sources jar) to `polyfrost.maven.url`, or `<polyfrost.maven.base>/releases` (repo.polyfrost.org by default). `mod.group` defaults to `polyfrost.group`, then `org.polyfrost`. |
| `mavenRepositories(vararg names)` | none | Publishes to `https://repo.polyfrost.org/<name>` for each name, as a repository with that name that sends the credentials with basic authentication, instead of the one `polyfrost` repository at `/releases`. `mavenRepositories("releases", "snapshots")` publishes every release to both. A dry run writes each one to root `build/polyfrost-maven-dry-run/<name>/`. |
| `mavenPublication` | `mod` | Name of the Maven publication, which names the tasks too, like `publishModPublicationToPolyfrostRepository`. |
| `mavenArtifactId` | `{id}-{mc}-{loaderId}` | Maven artifact ID. PolyPlus, for example, publishes as plain `{id}`. |
| `mavenVersion` | `{version}` | Maven version. `{version}` here is the build version, so beta builds keep their `-beta` suffix. |
| `mavenDependencies` | `false` | Publishes the `java` component instead of the two jars, so the POM lists the mod's `api` and `implementation` dependencies. A library that other mods build against needs this. |
| `displayName` | `{name} {version} ({loader} {minecraft})` | Name of each upload on Modrinth and CurseForge. |
| `versionNumber` | `{version}+{mc}-{loaderId}` | Modrinth version number of each upload. By default every file has its own, so Modrinth's Maven and version links can tell them apart. |
| `releaseType` | unset | `stable`, `beta` or `alpha` for every upload. Unset, the type comes from `mod.version`, see [Releasing](releasing.md). |
| `rawChangelog` | `false` | Uploads the changelog section as written: every line between the `## <mod.version>` heading (with or without brackets and a leading `v`) and the next `## ` heading, trimmed. Off, the section is rendered as Keep a Changelog Markdown. |

`displayName`, `versionNumber`, `mavenArtifactId`, `mavenVersion`, `jarName` and `jarVersion` are templates. `{id}` is `mod.id`, `{name}` is `mod.name`, `{version}` is `mod.version`, `{loader}` is the loader's name (`Fabric`, `NeoForge`), `{loaderId}` is its ID (`fabric`), `{mc}` is the node's Minecraft version and `{minecraft}` is `mod.mc_releases` as a range like `26.1-26.1.2`. An unknown token fails with rule `publish.release-name`.

Automatic required dependencies:

| Platform | Added |
|---|---|
| Modrinth | `oneconfig` when `oneconfig(...)` is called; `osl` on Ornithe when `fabric.mod.json` depends on an OSL module (`osl` or `osl-*`), directly or through `onlyOn("ornithe") { depends(...) }`; `kotlin-for-forge` on NeoForge and Forge with Kotlin; otherwise `fabric-api` when `fabricApi` is on; and `fabric-language-kotlin` on Fabric and Ornithe with Kotlin. |
| CurseForge | `oneconfig` when `oneconfig(...)` is called; `kotlin-for-forge` on NeoForge and Forge with Kotlin; otherwise `fabric-api` when `fabricApi` is on; and `fabric-language-kotlin` on Fabric with Kotlin. |

On NeoForge and Forge nodes, Fabric-only slugs are dropped from both lists, including the ones from `requires(...)` and `optional(...)`. These are `fabric-api`, `fabric-language-kotlin`, `osl`, `modmenu` and `fabric`.

When the Compose compiler plugin is applied, the Gradle property `publish.modrinth.compose-bundle` (Modrinth) or `publish.curseforge.compose-bundle.slug` (CurseForge) adds the compose bundle as a required dependency. These are read as Gradle properties, not TOML keys. An `optional` slug that is also required is dropped from the optional list.

`lint { }`:

| Member | Default | Meaning |
|---|---|---|
| `error(vararg checks)` | none | Sets Error Prone checks, including mixin-lint checks, to ERROR. |
| `warn(vararg checks)` | none | Sets them to WARN. |
| `disable(vararg checks)` | none | Turns them OFF. |
| `ignoreLangKeys(vararg keys)` | none | Strings that start with `<modid>.` but are not translation keys, such as system property names kept in a list. `validateLang` skips them. |
| `javaPackages(vararg packages)` | none | Packages, with their subpackages, whose Java classes `PreferKotlin` allows. |
| `noMixinPackages` | `org.polyfrost` | Packages, with their subpackages, that mixins may not target (`OwnCodeMixin`). `noMixinPackages.add("...")` adds to the default, `noMixinPackages = setOf(...)` replaces it. |
| `allowMixinPackages` | empty | Packages, with their subpackages, that mixins may target although `noMixinPackages` covers them, such as a copy of another project that a mod bundles: `allowMixinPackages.add("...")`. |
| `javaWarningsAsErrors` | `true` | Adds `-Werror` to every `JavaCompile`. |
| `kotlinWarningsAsErrors` | `true` | Sets `allWarningsAsErrors` on every Kotlin compilation. |

A check listed in two of `error`, `warn` and `disable` fails the build.

`tests { }`:

| Member | Default | Meaning |
|---|---|---|
| `mixinTest` | `true` | Generates and runs `MixinTest`. Only Fabric and Ornithe nodes get it. |
