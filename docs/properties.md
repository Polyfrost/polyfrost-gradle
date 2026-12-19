# Properties and the catalog

The plugin ships a TOML catalog of defaults at `plugin/src/main/resources/org/polyfrost/gradle/catalog.toml`. A mod only sets the keys it needs to change.

## Lookup order

For a node, a key is looked up in this order. The first value found wins.

1. `stonecutter.properties.toml`, scoped tables, in the order `["<node>"]`, `["<mc>"]`, `["<loader>"]`.
2. Stonecutter's structured properties, with the node's Minecraft version and loader set as tags. In Stonecutter 0.10, a key missing there falls back to a Gradle property of the same name.
3. `stonecutter.properties.toml`, top-level key.
4. The catalog, scoped tables, in the order `["<node>"]`, `["<mc>"]`, `["<loader>"]`.
5. The catalog, top-level key.

- A table is a scope when its name starts with a digit or is a loader ID (`fabric`, `ornithe`, `neoforge`, `forge`). Other tables are flattened into dotted keys, so `[deps]` with `junit = "..."` is `deps.junit`.
- Some keys are only read from the mod (steps 1 to 3), never from the catalog: `mod.id`, `mod.name`, `mod.version`, `mod.group`, `mod.description`, `publish.*`, `deps.osl`.
- List values such as `mod.mc_releases` use the same order.
- A required key that is missing everywhere fails with rule `core.missing-version-property` and names the table to add it to.

The root tasks (`releasePreflight`, `tagRelease`, the changelog tasks) read `mod.version` and `publish.*` from the top level of `stonecutter.properties.toml` only.

## Catalog defaults

| Key | Scope | Value |
|---|---|---|
| `deps.oneconfig` | global | `1.12.1` |
| `deps.junit` | global | `6.1.3` |
| `deps.errorprone` | global | `2.53.0` |
| `deps.compose_rules` | global | `0.6.10` |
| `deps.mixinextras` | global | `0.5.5` |
| `deps.mixin` | global | `0.8.7`, the Mixin annotation processor for Forge 1.20.1 |
| `deps.mixinconstraints` | global | `1.2.0` |
| `deps.mcp_config`, `mod.pack_format` | `1.20.1` | `1.20.1-20230612.114412`, `15` |
| `deps.fabric_loader` | `fabric`, `ornithe`; `26.4` | `0.19.5`; `0.20.1` on 26.4 |
| `deps.neoforge` | 1.21.1 | `21.1.268` |
| `deps.forge` | 1.20.1 | `47.4.29` |
| `deps.kotlinforforge` | `1.21.1-neoforge` and `1.20.1-forge` | `5.13.0` on NeoForge 1.21.1, `4.13.0` on Forge 1.20.1 |
| `deps.kotlinforforge_kotlin` | `1.20.1-forge` | `2.4.21`, the Kotlin that Kotlin for Forge 4.13.0 bundles |
| `deps.feather_build` | `1.8.9` | `2` |
| `deps.osl_entrypoints` | `1.8.9` | `0.6.1+mc13w16a-mc1.14.4` |
| `deps.pylon` | `1.8.9` | `0.2.6` |
| `deps.fabric_language_kotlin` | `fabric`, `ornithe` | `1.14.4+kotlin.2.5.0` |
| `mod.mc_compat` | each version | e.g. `~26.4`, `1.21.11` |
| `mod.mc_releases` | each version | e.g. `["26.1", "26.1.1", "26.1.2"]` |
| `deps.fabric_api` | each Fabric version | e.g. `0.170.0+26.4.1` |

## Keys the plugin reads

| Key | Source | Used for |
|---|---|---|
| `mod.id` | mod only, required | Mod ID, `archivesName`, `<modid>$` mixin prefix, lang key prefix. |
| `mod.name` | mod only, required | Root project name. |
| `mod.version` | mod only, required | Version, changelog section, tag `v<mod.version>`. |
| `mod.group` | mod only | Maven group of the mod and its API. Defaults to the Gradle property `polyfrost.group`, then `org.polyfrost`. A [namespaced build](tasks.md#property-namespace) has no `org.polyfrost` default and fails without one of them. |
| `mod.description` | mod only | `${mod_description}` in `fabric.mod.json`. Empty when unset. |
| `mod.mc_compat` | mod or catalog, required | `${minecraft_version_range}` in `fabric.mod.json`. |
| `mod.mc_releases` | mod or catalog | Game versions on Modrinth and CurseForge. Falls back to the node's Minecraft version. |
| `deps.minecraft` | mod or catalog | Minecraft dependency version, and the Minecraft part of the Forge version. Falls back to the node's Minecraft version. |
| `deps.fabric_loader` | mod or catalog, required | Fabric Loader, `${loader_version}`, `fabric-loader-junit`. |
| `deps.fabric_api` | mod or catalog | Fabric API on Fabric nodes when `fabricApi` is on. |
| `deps.neoforge` | mod or catalog, required on NeoForge | NeoForge version, and the lower bound of the `neoforge` dependency. |
| `deps.forge` | mod or catalog, required on Forge | Forge version, and the lower bound of the `forge` dependency. |
| `deps.kotlinforforge` | mod or catalog | Kotlin for Forge on NeoForge and Forge when Kotlin is applied, and the `kotlinforforge` dependency in the generated mods file. |
| `deps.kotlinforforge_kotlin` | mod or catalog | Kotlin version that Kotlin for Forge bundles, which caps the Kotlin `apiVersion`. Read from the Kotlin for Forge POM when unset. |
| `deps.mixinextras` | mod or catalog | MixinExtras for Forge 1.20.1. |
| `deps.mixin`, `deps.mcp_config` | mod or catalog | Mixin processor and MCPConfig for Forge 1.20.1. |
| `deps.mixinconstraints` | mod or catalog | MixinConstraints when `mixinConstraints()` is called. |
| `mod.pack_format` | mod or catalog | `pack_format` of the generated `pack.mcmeta` on Forge 1.20.1. |
| `deps.oneconfig` | mod or catalog | OneConfig and `${oneconfig_version}`. |
| `deps.feather_build` (or `feather_build`) | mod or catalog | Feather build on Ornithe. |
| `deps.osl` (or `deps.osl_version`) | mod only | OSL through Ploceus `dependOsl`, when set. |
| `deps.osl_entrypoints` | mod or catalog | OSL entrypoints for the Ornithe test bootstrap. |
| `deps.pylon` | mod or catalog, required on Ornithe | Pylon, which replaces the excluded LWJGL 2, as `modCompileOnly` and `modLocalRuntime`. |
| `deps.fabric_language_kotlin` | mod or catalog | Fabric Language Kotlin as `modLocalRuntime` on Fabric and Ornithe when Kotlin is applied. |
| `deps.junit` | mod or catalog | JUnit Jupiter. |
| `deps.errorprone` | mod or catalog | Error Prone core. |
| `deps.compose_rules` | mod or catalog | Compose Detekt rules. |
| `publish.modrinth` (or `publish.modrinth.id`) | mod only | Modrinth project ID. An empty value turns Modrinth off. |
| `publish.curseforge` (or `publish.curseforge.id`) | mod only | CurseForge project ID. An empty value turns CurseForge off. |
| `publish.github` | mod only | GitHub repository for the release, as `owner/name`. Unset means the repository `origin` points at. An empty value turns GitHub off. |
| `integration.<modid>` | mod or catalog | Version of a mod used with `integration(...)`. |

`loomx.loom_version` is rejected (rule `core.pinned-loom`), in `stonecutter.properties.toml` and in Gradle properties. The plugin ships Fabric Loom `1.19.7`. To change Loom, update the plugin.
