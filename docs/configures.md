# What the plugin configures

On each node, `org.polyfrost.mod` sets up:

- ModDevGradle on NeoForge nodes and its `legacyforge` plugin on Forge 1.20.1 nodes (see [NeoForge and Forge nodes](loaders.md#neoforge-and-forge-nodes)). Everything about Loom, mappings and run configs below is for Fabric and Ornithe only.
- Loom on Fabric nodes, through loom-back-compat with Mojang mappings. Ornithe nodes apply `net.fabricmc.fabric-loom-remap` and `ploceus`, set intermediary generation 2, exclude `org.lwjgl.lwjgl` from every configuration, and add Pylon at `deps.pylon` in its place as `modCompileOnly` and `modLocalRuntime`. Fabric and Ornithe nodes with Kotlin get Fabric Language Kotlin at `deps.fabric_language_kotlin` as `modLocalRuntime`, since the mod JSON check requires Kotlin mods to depend on it.
- Feather gen2 mappings on Ornithe, at `deps.feather_build`, with the plugin's `feather-overrides.tiny` layered on top. It gives the 1.8.9 classes and members that mods share with modern code their Minecraft 1.21.1 Mojang names, so shared sources need fewer Stonecutter replacements. It only lists names some mod uses. Add a missing one to `plugin/src/main/resources/org/polyfrost/gradle/feather-overrides.tiny` rather than writing a replacement. A mod's own `mappings/feather-overrides.tiny` is not read.
- Minecraft and Fabric Loader, plus OneConfig when `oneconfig()` is called. Fabric nodes also get Fabric API unless `fabricApi` is off.
- Java source, target, `release` and Kotlin `jvmTarget` for the Minecraft version, an Adoptium toolchain and `withSourcesJar()`. Java compiles with the JDK Gradle runs on when it is at least that level and at least 21. Otherwise it uses an Adoptium 25 compiler.

  | Minecraft | Java |
  |---|---|
  | 26.1 and newer | 25 |
  | 1.20.5 to 26.0 | 21 |
  | 1.18 to 1.20.4 | 17 |
  | 1.17 | 16 |
  | older (1.8.9) | 25 |

- Loom's `fabricModJsonPath`, which is the root `src/main/resources/fabric.mod.json`. When `src/main/resources/<modid>.ct` (or the file `polyfrost { classTweaker }` names) exists, Stonecutter processes it into `.gradle/polyfrost/processed.ct` in the node directory, where `clean` keeps it for the configuration cache, and Loom uses it as the access widener. Vineflower gets `mark-corresponding-synthetics=1`.
- Run configs with `preferGradleTask`, generated IDE run configs, the root `run/` directory (`run/ornithe` on Ornithe, so 1.8.9 options and worlds stay apart), `-Dmixin.debug.export=true`, and no server run. `-PautoWorld=<world>` adds `--quickPlaySingleplayer <world>`. Ornithe on macOS adds `-XstartOnFirstThread`.
- `processResources` expanding `fabric.mod.json` on every loader, with `mod_id`, `mod_name`, `mod_version`, `mod_description`, `java_version`, `oneconfig_version`, `minecraft_version_range` and `loader_version`, plus `modJson { property(...) }`. In every mixin config that `fabric.mod.json` or `modJson { onlyOn(...) }` lists, `${java}` becomes `JAVA_<n>`.
- Fletching Table's mixin registration on `main`, for every mixin config in the root `src/main/resources` (a `.json` file with `"package"` and `"minVersion"` or `"compatibilityLevel"`). Each `@Mixin` class compiled for the node is added to the config whose `package` it is in, so the configs need no class lists, versioned entries or stub classes. Leave the `mixins`, `client` and `server` arrays empty or out. `@MixinEnvironment("<config file name>")` from `dev.kikugie.fletching_table.mixin` picks a config by hand, `@MixinEnvironment(type = Env.CLIENT)` puts a class under `client`, and `@MixinIgnore` keeps a class out, e.g. one a config plugin adds itself.
- The jar, with `version = "<mod.version>+<mc>"` (`"<mod.version>+<mc>-<loader>"` on NeoForge and Forge), `archivesName = <mod.id>`, and the root `LICENSE`, `LICENSE.md` or `LICENSE.txt` (the first one found) packed as `<file>_<modid>`.
- Repositories for Polyfrost (with `mavenLocal`, filtered to `org.polyfrost`), FabricMC, OrnitheMC, Deftu, TerraformersMC (plus OrnitheMC for `com.terraformersmc`, where Mod Menu for 1.8.9 lives), CloverClient, Hypixel, Bawnorton, ParchmentMC, Gegy, TauMC (`dev.rdh`), KikuGie snapshots (`dev.kikugie.fletching-table`), CurseMaven, Modrinth, Kotlin for Forge (`thedarkcolour`), Google (`androidx`), Sonatype snapshots (`net.kyori`), Compose dev (`org.jetbrains.skiko`), and the Maven Central mirror. Each one is filtered to its groups where the groups are known. On Ornithe nodes, `org.lwjgl` comes only from Maven Central, because Mojang's library repo has LWJGL 3 jars without every platform's natives. ModDevGradle adds its own repositories on NeoForge and Forge nodes, and the NeoForged repo is also used for Mixin (`org.spongepowered`) and MCPConfig (`de.oceanlabs.mcp`).
