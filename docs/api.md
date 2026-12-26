# API and integrations

`api()` must be called directly inside `polyfrost { }` while `build.gradle.kts` is evaluated (rule `api.late-api-call`). Setting `apiEnabled` directly instead fails the build (rule `api.direct-flag`).

- It creates the `api` source set (`src/api/java`, `src/api/kotlin`). `main` and `test` compile against it, and its classes and sources go into the mod jar and the sources jar.
- Kotlin's [explicit API mode](https://kotlinlang.org/docs/whatsnew14.html#explicit-api-mode-for-library-authors) is on for `src/api`, so every declaration there needs its visibility and its return type. The rest of the mod is not affected.
- `src/api` cannot use code from `src/main`, but `main` and `test` can use its `internal` declarations. When an API function needs the mod itself, give the API an `internal` hook and let the mod set it.
- On Fabric and Ornithe below 26.1, Loom remap configurations are created for it and `remapApiJar` builds the API jar. Its manifest has `Fabric-Loom-Remap: true`, so Loom remaps it for the mods that use it, also without a `fabric.mod.json`. On 26.x, NeoForge and Forge the plain `apiJar` is used.
- It publishes `<mod.group>:<modid>-api-<mc>-<loader>:<mod.version>` with sources, through the same Maven target as `publishing { maven = true }`. On a beta build the version has the beta suffix. This publication exists whenever `api()` is called, even with `maven = false`, and `publishMods` publishes it along with the mod. Its POM lists no dependencies: a mod that uses the API already has the ones it needs, such as Minecraft and Kotlin.
- With Kotlin, the Kotlin ABI validation checks the API against `abi/<node>.api` (rule `api.abi-changed`). Update the dump with `./gradlew :<node>:updateKotlinAbi` and commit it. Without Kotlin there is no ABI check, and the build warns (rule `api.abi-needs-kotlin`).

`integration("<modid>", optional = false, group = null, modrinth = "<modid>")` compiles against another mod's API.

- It adds `<group>:<modid>-api-<mc>-<loader>:<v>` as a compile-only dependency and the full mod from Modrinth as a dev runtime dependency. `<group>` is the `group` argument, or else `polyfrost.group`, or else `org.polyfrost` (see [Property namespace](tasks.md#property-namespace) for namespaced builds), so pass `group = "org.polyfrost"` when a namespaced build integrates a Polyfrost mod. On Fabric and Ornithe they go into `modCompileOnly` and `modLocalRuntime`, on NeoForge into `compileOnly` and `localRuntime`, and on Forge into `modCompileOnly` and `modRuntimeOnly`.
- The full mod is `maven.modrinth:<modrinth>:<v>+<mc>-<loader>`, the version number that `publishMods` gives an upload by default. Pass `modrinth = "<slug>"` when the slug isn't the mod ID, such as `hitbox` for PolyHitbox. With `modrinth = null` it is `<group>:<modid>-<mc>-<loader>:<v>` from Maven instead, for a mod with `publishing { maven = true }` or one in your `mavenLocal()`.
- The version comes from `integration.<modid>` in `stonecutter.properties.toml`, at the top or under a Minecraft version table (rule `api.integration-version`).
- `checkIntegrations` requires a required integration under `depends` in `fabric.mod.json`, and keeps an optional one out of `depends` (rule `api.integration-depends`).
- The provider calls integrating mods through the Fabric entrypoint `"<modid>:integration"`, where `<modid>` is the provider (rule `api.integration-entrypoint`). The integrating mod lists its class under that entrypoint and keeps every reference to the provider's API inside it. The provider reads it with `FabricLoader.getInstance().getEntrypointContainers("<modid>:integration", <ApiType>.class)`. On NeoForge and Forge the entrypoint lands in the integrating mod's own `[modproperties.<its modid>]` table of the generated `neoforge.mods.toml` or `mods.toml`, and the provider reads it from there.

| Rule | Severity |
|---|---|
| `api.late-api-call` | ERROR |
| `api.direct-flag` | ERROR |
| `api.abi-changed` | ERROR |
| `api.abi-needs-kotlin` | WARNING |
| `api.integration-version` | ERROR |
| `api.integration-depends` | ERROR |
| `api.integration-entrypoint` | ERROR |
