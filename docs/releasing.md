# Releasing

## Changelog and release steps

The changelog follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). `changelogLint` enforces it.

- The first line is `# Changelog`.
- `## [Unreleased]` comes before every release section, once.
- Release headings read `## [x.y.z] - YYYY-MM-DD` with a real date. `[YANKED]` after the date is allowed.
- Releases go from newest to oldest, with no duplicate versions. A non-semver version is a WARNING and is ordered leniently.
- The only categories are `### Added`, `### Changed`, `### Deprecated`, `### Removed`, `### Fixed` and `### Security`.
- Every release section that `CHANGELOG.md` had at the last git tag is still there.
- Link references are not required.

```markdown
# Changelog

## [Unreleased]

### Fixed

- Sprint no longer stops when the inventory opens.

## [1.3.4] - 2026-10-02

### Added

- Toggle sneak.
```

### Step by step

1. While working, add entries under `## [Unreleased]`. On pull requests `changelogRequireEntry` fails when anything in a `src/` directory changed (outside `buildSrc/`) and `[Unreleased]` did not. Pass `-Ppolyfrost.skipChangelog` when a change needs no entry.
2. Set `mod.version` in `stonecutter.properties.toml` to the version you are releasing.
3. Run `./gradlew patchChangelog`. It moves the `[Unreleased]` entries into `## [<mod.version>] - <today>` and leaves an empty `## [Unreleased]` above it. It fails when `[Unreleased]` is empty or the version already has a section.
4. Run `./gradlew changelogLint validateChangelog`.
5. Commit, push to the default branch, then run `git fetch origin`.
6. Dry run: `./gradlew publishMods tagRelease -Ppolyfrost.publish.dryRun`. Each upload prints its changelog and writes it to `versions/<node>/build/publishMods/<task>-changelog.md`. Preflight problems are warnings, and the tag is skipped.
7. Release: `./gradlew publishMods tagRelease`. Add `publish` when the mod publishes to Maven.

What happens in step 7:

- `releasePreflight` runs before any upload. It fails when the build is not in a git clone with commits, the working tree is dirty, HEAD is not on `origin/<default branch>`, `v<mod.version>` points at another commit, the changelog section is missing, undated or empty, or this is a [beta build](#beta-builds). On a dry run these are warnings.
- Each node uploads its jar to Modrinth and CurseForge. The name reads like `PolySprint 1.3.5 (Fabric 1.21.11)`, or `(Fabric 26.1-26.1.2)` when the file covers several game versions. The Modrinth version number is `1.3.5+1.21.11-fabric`, so every file has its own. Both can be changed in [`publishing { }`](dsl.md). The changelog is the `## [<mod.version>]` section as Markdown, without header and link references, or the section exactly as written with `publishing { rawChangelog = true }`. Stonecutter runs `publishModrinth` and `publishCurseforge` node by node.
- `tagRelease` runs after every publish task in the build. It skips the tag on a dry run: when a Modrinth or CurseForge project ID or token is missing, when `-Ppolyfrost.publish.dryRun` is set, or when any upload in the build is a dry run. If any publish task failed, it does not tag. Otherwise it creates the annotated tag `v<mod.version>` at HEAD, with the changelog section as its message. Then it runs `git push origin refs/tags/v<mod.version>`, unless `release { push = false }` or `-Ppolyfrost.release.noPush`.
- `tagRelease` never moves an existing tag. When the tag already points at HEAD, it does not create it again, but it still pushes it. It never creates a GitHub release.

Dry runs:

- Modrinth and CurseForge are a dry run when either project ID is missing, either token is missing, or `-Ppolyfrost.publish.dryRun` is set. An empty ID turns that platform off instead. The tokens are the Gradle properties `modrinth.token` and `curseforge.token`. The older names `publish.modrinth.token` and `publish.curseforge.token` work too, and are read only when the new name is not set at all. A new name set to an empty value counts as a missing token.
- 1.8.9 (Ornithe) is Modrinth-only. CurseForge has no Ornithe loader.
- Maven is a dry run when `polyfrostRepoUsername` or `polyfrostRepoToken` is missing, or `-Ppolyfrost.publish.dryRun` is set. A dry run publishes into root `build/polyfrost-maven-dry-run/`. A `file:` URL in `-Ppolyfrost.maven.url` is never a dry run. A Maven dry run does not stop `tagRelease`.

## Beta builds

A beta build is a private build for testers. It can never be released.

Turn it on with `-Ppolyfrost.beta=true` or the environment variable `POLYFROST_BETA=true`. The Gradle property wins when both are set, and only `true` counts.

- The version becomes `<mod.version>-beta`, a semver pre-release. It appears in the jar name, in `fabric.mod.json` and `mods.toml`, and in `@MOD_VERSION@`. Crash reports show it too. The changelog and tag tasks keep using the plain `mod.version`.
- Every node writes `<modid>-build.properties` at the root of the jar, beta or not, unless `polyfrost { buildInfo = false }`:

  ```properties
  beta=true
  version=1.3.5-beta
  ```

  A mod reads it to change its behaviour for testers, such as using a staging backend:

  ```kotlin
  val isBeta: Boolean = MyMod::class.java.getResourceAsStream("/mymod-build.properties")
      ?.use { stream -> Properties().apply { load(stream) }.getProperty("beta").toBoolean() }
      ?: false
  ```

- `releasePreflight` and `tagRelease` fail with rule `release.beta-build`, so nothing uploads to Modrinth, CurseForge or repo.polyfrost.org and no tag is made. On a dry run, such as with `-Ppolyfrost.publish.dryRun`, `releasePreflight` only warns and `tagRelease` skips the tag, so the release can still be checked. `publishToMavenLocal` is allowed.
- On CI, pass `beta: true` to the reusable workflow. The jars are uploaded as `beta-jars-<node>` artifacts.

The release type comes from `mod.version`, unless `publishing { releaseType }` sets it. A pre-release tag with `alpha` in it, like `2.3.0-alpha.1`, uploads as alpha. Any other pre-release tag, like `2.3.0-beta.2` or `2.3.0-rc.1`, uploads as beta, and a plain version uploads as stable. Those are public uploads, unlike beta builds, which never leave your machine or CI.
