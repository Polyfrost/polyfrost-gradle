# What the plugin configures

On each node, `org.polyfrost.mod` sets up:

- [Polyfrost's ModDevGradle fork](https://github.com/Polyfrost/ModDevGradle), which supports isolated projects, on NeoForge nodes and its `legacyforge` plugin on Forge 1.20.1 nodes (see [NeoForge and Forge nodes](loaders.md#neoforge-and-forge-nodes)). Everything about Loom, mappings and run configs below is for Fabric and Ornithe only.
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
- Fletching Table's mixin registration on `main`, for every mixin config in the root `src/main/resources` (a `.json` file with `"package"` and `"minVersion"` or `"compatibilityLevel"`). Each `@Mixin` class compiled for the node is added to the config whose `package` it is in, so the configs need no class lists, versioned entries or stub classes. Leave the `mixins`, `client` and `server` arrays empty or out. `@MixinEnvironment("<config file name>")` from `dev.kikugie.fletching_table.mixin` picks a config by hand, `@MixinEnvironment(type = Env.CLIENT)` puts a class under `client`, and `@MixinIgnore` keeps a class out, e.g. one a config plugin adds itself. The filled-in list is sorted by name, and mixins with the same priority apply in list order. When two of the mod's own hooks at the same place depend on each other, set `order` on them, above all when you move from a hand-written list.
- For mods with a mixin config, the [shared mixin plugin](#the-shared-mixin-plugin), bundled in the jar and named in every one of those mixin configs that has no `"plugin"` of its own.
- The jar, with `version = "<mod.version>+<mc>"` (`"<mod.version>+<mc>-<loader>"` on NeoForge and Forge), `archivesName = <mod.id>`, and the root `LICENSE`, `LICENSE.md` or `LICENSE.txt` (the first one found) packed as `<file>_<modid>`.
- The sources jar, with only Java and Kotlin files and license texts. Assets, natives and other resources stay out.
- On Fabric and Ornithe, Loom's `uncompressNestedJars`, so nested jars are compressed once, as part of the mod jar, which makes it smaller. `loom { uncompressNestedJars = false }` turns it off.
- Repositories for Polyfrost (with `mavenLocal`, filtered to `org.polyfrost` and left out of [release builds](releasing.md)), FabricMC, OrnitheMC, Deftu, TerraformersMC (plus OrnitheMC for `com.terraformersmc`, where Mod Menu for 1.8.9 lives), CloverClient, Hypixel, ParchmentMC, Gegy, Bawnorton (`com.github.bawnorton`) and TauMC (`dev.rdh` and `org.embeddedt.celeritas`), both looked up first among the copies in the Polyfrost Maven, KikuGie snapshots (`dev.kikugie.fletching-table`), CurseMaven, Modrinth, Kotlin for Forge (`thedarkcolour`), Google (`androidx`), Sonatype snapshots (`net.kyori`), Compose dev (`org.jetbrains.skiko`), and the Maven Central mirror. Each one but Maven Central is filtered to its groups. So are the ones Loom, Ploceus and ModDevGradle add: Mojang's library repo is only asked for what Maven Central lacks, such as `com.mojang` and patched LWJGL builds. On Ornithe nodes, `org.lwjgl` comes only from Maven Central, because Mojang's library repo has LWJGL 3 jars without every platform's natives. The NeoForged repo is also used for Mixin (`org.spongepowered`) and MCPConfig (`de.oceanlabs.mcp`).

## The shared mixin plugin

`org.polyfrost.mixin.PolyfrostMixinPlugin` leaves out `@Pseudo` mixins whose target class doesn't exist, usually because the player doesn't have that mod. Mixin would log an "Error loading class" warning for each of them. A mixin without `@Pseudo` is never left out, so a wrong target still shows up in the log. With `mixinConstraints()`, configs get `PolyfrostConstraintsPlugin` instead, which also follows MixinConstraints' annotations.

A mod that needs more writes its own plugin, extends one of the two and names it in the config. Call `super` in the methods it overrides:

```java
public class ExampleMixinPlugin extends PolyfrostMixinPlugin {
    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return super.shouldApplyMixin(targetClassName, mixinClassName) && ExampleConfig.allows(mixinClassName);
    }
}
```

Mixin asks the plugin about every target on its own, so a mixin with several targets applies to the ones that exist. It doesn't ask about mixins that `getMixins()` returns, so leave those out there yourself.
