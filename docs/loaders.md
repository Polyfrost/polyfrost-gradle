# Nodes and loaders

Every Stonecutter node is named `<minecraft version>-<loader>`. The loader comes from the suffix after the last `-`.

Default node list (`PolyfrostSettingsExtension.DEFAULT_VERSIONS`):

```
1.8.9-ornithe
1.21.1-fabric
1.21.4-fabric
1.21.5-fabric
1.21.8-fabric
1.21.10-fabric
1.21.11-fabric
26.1-fabric
26.2-fabric
26.3-fabric
```

The list is every Minecraft version in `minecraft` crossed with every loader in `loaders`, minus `exclude(...)`. Ornithe only builds 1.8.9, and Fabric builds everything else. NeoForge and Forge never build 1.8.9, and only build a version when the catalog has `deps.neoforge` or `deps.forge` for it. NeoForge builds every version from 1.21.1 to 26.3. Forge builds 1.20.1 only. 1.20.1 has no NeoForge node.

Nodes listed by hand with `versions(...)` are checked too. A Forge node for any version other than 1.20.1 fails in settings and points to the NeoForge node. A NeoForge or Forge node on 1.8.9 fails and points to `1.8.9-ornithe`.

1.20.1 is not in the default list. Add it with `minecraft(...)`, which replaces the whole list:

```kotlin
polyfrost {
    minecraft("1.20.1", "1.21.1", "1.21.11", "26.3")
    loaders("fabric", "forge")
}
```

OneConfig has no 1.20.1 build, so a mod that calls `oneconfig()` can't add 1.20.1 nodes.

A mod on all four loaders:

```kotlin
polyfrost {
    minecraft("1.8.9", "1.20.1", "1.21.1", "1.21.11", "26.3")
    loaders("ornithe", "fabric", "neoforge", "forge")
}
```

`vcsVersion` defaults to the Fabric node with the newest Minecraft version (`26.3-fabric` for the default list). If there is no Fabric node, it falls back to the last node.

| Loader | Suffix | Build |
|---|---|---|
| Fabric | `fabric` | Fabric Loom through loom-back-compat, Mojang mappings. |
| Ornithe | `ornithe` | Fabric Loom remap plus Ploceus, Feather gen2 mappings, intermediary gen 2. |
| NeoForge | `neoforge` | ModDevGradle `2.0.149` at `deps.neoforge`. |
| Forge | `forge` | 1.20.1 only, through ModDevGradle's `legacyforge` plugin at `deps.forge`, reobfuscated to SRG names. |

- A node name without a known loader suffix fails in settings with rule `core.node-name`.
- Stonecutter gets a constant per loader on every node, so `//? if fabric {`, `//? if ornithe {`, `//? if neoforge {` and `//? if forge {` work in sources. `//? if forgelike {` is true on NeoForge and Forge nodes.
- NeoForge code builds on Forge through `replacements { forgePackages() }`, which is on by default. On Forge nodes it rewrites `net.neoforged.neoforge.common.NeoForge` to `net.minecraftforge.common.MinecraftForge`, `net.neoforged.neoforge.` to `net.minecraftforge.`, `net.neoforged.fml.` to `net.minecraftforge.fml.`, `net.neoforged.bus.api.` to `net.minecraftforge.eventbus.api.`, and `NeoForge.EVENT_BUS` to `MinecraftForge.EVENT_BUS`, so an imported `NeoForge` works on both. The Forge 1.20.1 and NeoForge APIs differ beyond package names, so event code still needs `//? if neoforge` and `//? if forge` blocks.
- With the rewrite on, the shared sources hold only NeoForge names, even inside `//? if forge` blocks. Write `net.neoforged.fml.common.Mod`, not `net.minecraftforge.fml.common.Mod`. A Forge name written by hand would come back as a NeoForge name when you switch away from a Forge node, so `polyfrostForgePackages` (part of `check` and `polyCheck`, rule `core.forge-packages`) fails on any `net.minecraftforge.` name or `MinecraftForge.EVENT_BUS` and gives the NeoForge name to use. It checks nothing while a Forge node is active, or when the build has no Forge node. Set `forgePackages(false)` to write Forge names yourself.

## NeoForge and Forge nodes

- `fabric.mod.json` stays the only metadata file you write. `generateModsToml` writes `META-INF/neoforge.mods.toml` (NeoForge) or `META-INF/mods.toml` (Forge) from it, after the placeholders and `modJson { onlyOn(...) }` are applied. It maps:
  - `id`, `version`, `name`, `description`, `authors`, `contributors`, `icon`, `license`, `contact.issues`, and `contact.homepage` or `contact.sources`;
  - `depends`, `recommends` and `suggests`, plus `breaks` and `conflicts` on NeoForge, with Fabric ranges turned into Maven ranges;
  - entrypoints whose name has a `:` (such as `oneconfig:config`), into `[modproperties.<modid>]`;
  - `environment: client` into client-side dependencies, plus `clientSideOnly` and `displayTest = "IGNORE_ALL_VERSION"` on Forge.
- `license` is required. The loader, `minecraft` (from `mod.mc_compat`) and, for Kotlin mods, `kotlinforforge` are added as required dependencies.
- Fabric-only dependencies are left out: `fabricloader`, `fabric`, every `fabric-*`, `osl*` and `quilt*`, `minecraft` and `java`.
- A hand-written `src/main/resources/META-INF/neoforge.mods.toml` or `mods.toml` replaces the generated one. Only `${mod_id}`, `${mod_name}` and `${mod_version}` are expanded in it.
- NeoForge lists the mixin configs as `[[mixins]]` and the access transformer as `[[accessTransformers]]`. Forge gets a `MixinConfigs` manifest attribute and the configs in its runs. MixinExtras ships with NeoForge. Forge gets it through jar-in-jar (see below).
- `<modid>.ct` is converted to `META-INF/accesstransformer.cfg`. Entries with no access transformer form, such as interface injection, are skipped with a warning (rule `loader.access-transformer`).
- With the Kotlin JVM plugin applied, the node depends on Kotlin for Forge at `deps.kotlinforforge` and uses the `kotlinforforge` language loader. A node without `deps.kotlinforforge` fails with rule `loader.kotlin-for-forge`.
- There are no entrypoints, so `validateModEntry` fails unless a class is annotated `@Mod("<modid>")` for that loader (rule `validation.mod-entry`), and Fabric entrypoint checks are skipped.
- Jar versions are `<mod.version>+<mc>-<loader>`, so they don't collide with the Fabric node's jars in `buildAndCollect`. `fabric.mod.json` and `<modid>.ct` stay out of the jar.
- The client run uses `run/neoforge` or `run/forge`, with `-Dmixin.debug.export=true`. `-PautoWorld=<world>` works here too.
- OneConfig's `org.polyfrost.oneconfig:<mc>-<loader>` is `implementation`, and its modules are `compileOnly`.
- The generated `MixinTest` is Fabric and Ornithe only. `prodSmokeTest` runs on Forge 1.20.1 too (see [Checks](checks.md#prodsmoketest)). On NeoForge it fails with a message that it isn't supported there.
- Kotlin for Forge bundles its own Kotlin library, and players get that one, not the compiler's. When it bundles an older Kotlin than the compiler, the node's Kotlin `apiVersion` is set to that version, so calling newer library functions is a compile error rather than a crash in game. The bundled version comes from `deps.kotlinforforge_kotlin` when set, which is for builds that pack Kotlin inside the jar (Kotlin for Forge 4.x on Forge 1.20.1). Otherwise it is read from the Kotlin for Forge POM.

## Forge 1.20.1

Forge 1.20.1 runs on SRG names, so its nodes build with ModDevGradle's `legacyforge` plugin. Newer versions are built on NeoForge.

- The published jar is `reobfJar`, which turns the mod's Mojang names into SRG names. `buildAndCollect` and the Modrinth and CurseForge uploads use it.
- Mixins get a refmap, `<modid>.refmap.json`, from the Mixin annotation processor at `deps.mixin`, with MixinExtras's processor next to it. Each mixin config gets `"refmap"` added in the processed resources when it doesn't have one. The processor only sees Java, so write mixins in Java on these nodes.
- MixinExtras is not part of Forge 1.20.1, so `mixinextras-forge` at `deps.mixinextras` ships through jar-in-jar.
- Access transformers there use SRG names for fields and methods. `generateSrgAccessTransformer` turns the converted `<modid>.ct` into SRG names, using MCPConfig at `deps.mcp_config` and Mojang's client mappings. It caches those mappings in the Gradle user home and fails on any entry it can't find a name for. ModDevGradle validates the result against the game.
- Other mods go through `modCompileOnly`, `modImplementation` and `modRuntimeOnly`, which remap their SRG names. Kotlin for Forge 4.x is `modImplementation`.
- Forge 1.20.1 needs `pack.mcmeta`. With none in `src/main/resources`, `generateModsToml` writes one with `mod.pack_format` (15 in the catalog) and the mod name as its description.
