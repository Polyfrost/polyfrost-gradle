# Releasing

## Changelog and release steps

The changelog follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). `changelogLint` enforces it.

- The first line is `# Changelog`.
- A prelude between the title and the first section links to `https://keepachangelog.com/`. The one in the example below does.
- `## [Unreleased]` comes before every release section, once.
- Release headings read `## [x.y.z] - YYYY-MM-DD` with a real date. `[YANKED]` after the date is allowed.
- Releases go from newest to oldest, with no duplicate versions. A non-semver version is a WARNING and is ordered leniently.
- The only categories are `### Added`, `### Changed`, `### Deprecated`, `### Removed`, `### Fixed` and `### Security`, and every entry sits under one.
- Every release section that `CHANGELOG.md` had at the last git tag is still there.
- Link references are not required.

```markdown
# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Fixed

- Sprint no longer stops when the inventory opens

## [1.3.4] - 2026-10-02

### Added

- Toggle sneak
```

### Step by step

1. While working, add entries under `## [Unreleased]`. On pull requests `changelogRequireEntry` fails when anything in a `src/` directory changed (outside `buildSrc/`) and `[Unreleased]` did not. When a change needs no entry, add a line `Changelog skipped: <reason>` to the pull request description. After adding it to an open pull request, push again, or have someone with write access rerun the failed job.
2. Set `mod.version` in `stonecutter.properties.toml` to the version you are releasing.
3. Run `./gradlew patchChangelog`. It moves the `[Unreleased]` entries into `## [<mod.version>] - <today>` and leaves an empty `## [Unreleased]` above it. It fails when `[Unreleased]` is empty or the version already has a section.
4. Run `./gradlew changelogLint validateChangelog`.
5. Commit, push to the default branch, then run `git fetch origin`.
6. Dry run: `./gradlew publishMods tagRelease -Ppolyfrost.publish.dryRun`. Each upload prints its changelog and writes it to `versions/<node>/build/publishMods/<task>-changelog.md`. Preflight problems are warnings, and the tag is skipped.
7. Release: `./gradlew publishMods tagRelease`. Add `publish` when the mod itself publishes to Maven. The artifact of [`api()`](api.md) needs no `publish`.

What happens in step 7:

- Nothing is uploaded before every file in the build is ready. Each project has a `prepareRelease` task that builds its jars and, on mod nodes, runs the [validation checks](checks.md#validation). Every upload waits for all the ones in the build. Uploading a single node with `:<node>:publishModrinth` prepares only that node.
- `releasePreflight` runs before any upload. It fails when the build is not in a git clone with commits, the working tree is dirty, HEAD is not on `origin/<default branch>`, `v<mod.version>` points at another commit, the changelog section is missing, undated or empty, `[Unreleased]` still has entries, or this is a [beta build](#beta-builds). On a dry run these are warnings, unless some upload in the build is live: a Modrinth, CurseForge or GitHub task that is not a dry run, or a real Maven repository. A build whose uploads all go to dry runs or local folders is a dry run too, unless it also runs `tagRelease`. When the release is live (some upload is live, or the build runs `tagRelease` with no dry-run uploads, every project ID set, and a token for at least one platform), it also asks origin for `v<mod.version>` and fails when origin has that tag at another commit or can't be reached. Then it warns about every platform the release skips, with rule `publish.missing-token`.
- Each node uploads its jar to Modrinth and CurseForge, with its sources jar as an extra file. The name reads like `PolySprint 1.3.5 (Fabric 1.21.11)`, or `(Fabric 26.1-26.1.2)` when the file covers several game versions. The Modrinth version number is `1.3.5+1.21.11-fabric`, so every file has its own. Both can be changed in [`publishing { }`](dsl.md). Both platforms list the mod as client-only. The changelog is the `## [<mod.version>]` section as Markdown, without header and link references, or the section exactly as written with `publishing { rawChangelog = true }`. Stonecutter runs `publishModrinth` and `publishCurseforge` node by node.
- With `publish.github` set, GitHub gets one release for the whole mod, named like `PolySprint 1.3.5`, on the tag `v<mod.version>`, with the changelog section as its notes. A beta or alpha version is marked as a pre-release. The root's `publishGithub` creates the release, then each node's `publishGithub` adds its jar and sources jar. These run after every other upload and `tagRelease`, so the release sits on the annotated tag, and a GitHub release that fails holds up nothing else. The build still fails at the end, and running it again adds only what is missing. Without `tagRelease` in the build, GitHub creates a plain tag at HEAD instead. The release is public as soon as the root's task is done, so it can miss files for a moment.
- `tagRelease` runs `releasePreflight` first, even on its own, and runs after every Modrinth, CurseForge and Maven publish task in the build. It skips the tag on a dry run: when any upload in the build is a dry run, when `-Ppolyfrost.publish.dryRun` is set, or when the build runs no live upload and either skips one or would be a dry run. A release that skips some platforms still gets its tag, and `tagRelease` repeats the warning about them. If any of those failed, was skipped, or did not run because something it depends on failed, it does not tag. Otherwise it creates the annotated tag `v<mod.version>` at HEAD, with the changelog section as its message. Then it runs `git push origin refs/tags/v<mod.version>`, unless `release { push = false }` or `-Ppolyfrost.release.noPush`. When the tag is missing locally but origin already has it at HEAD, as on a CI retry, it fetches that tag and pushes nothing.
- `tagRelease` never moves an existing tag. When the tag already points at HEAD, it does not create it again, but it still pushes it. The GitHub release is made by `publishGithub`, not by `tagRelease`.

Dry runs:

- All uploads are a dry run when the Modrinth or CurseForge project ID is missing, no platform in use has a token, or `-Ppolyfrost.publish.dryRun` is set. An empty ID turns that platform off instead. The tokens are the Gradle properties `polyfrost.modrinth.token`, `polyfrost.curseforge.token` and `polyfrost.github.token`. The GitHub token needs write access to the repository's contents. Without it, a release uses the login of the [GitHub CLI](https://cli.github.com) (`gh auth login`), so most people don't need a token of their own. That login alone doesn't count: a mod that also publishes to Modrinth or CurseForge still needs a token for one of them, or the build is a dry run. A token set to an empty value counts as missing. The old names `modrinth.token`, `curseforge.token`, `publish.modrinth.token` and `publish.curseforge.token` are not read. When one of them is set and its new name isn't, the build warns with rule `publish.renamed-property`. With a [property namespace](tasks.md#property-namespace), the tokens and the Maven login are read only from the namespaced keys, like `acme.modrinth.token`.
- GitHub releases are off until `publish.github` is set to the repository, as `owner/name`. Without them, no GitHub token or login is needed. Every Polyfrost mod sets it.
- 1.8.9 (Ornithe) goes to Modrinth and GitHub only. CurseForge has no Ornithe loader, so a mod with only Ornithe nodes needs no `publish.curseforge` and no CurseForge token.
- A build started with a task whose name begins with `publish` (except `publishToMavenLocal`) leaves `mavenLocal()` out, also on a dry run, so the jars are built against what everyone else can download. Repositories that `settings.gradle.kts` adds for plugins aren't affected.
- Maven is a dry run when `polyfrost.maven.username` or `polyfrost.maven.token` is missing, or `-Ppolyfrost.publish.dryRun` is set. A dry run publishes into root `build/polyfrost-maven-dry-run/`, or into one folder per repository there with `publishing { mavenRepositories(...) }`. A `file:` URL in `-Ppolyfrost.maven.url` is never a dry run. On a live release (see `releasePreflight` above), that counts as skipping Maven. `-Ppolyfrost.maven.url` also replaces the URL of a repository the build already declares under the same name. With `-Ppolyfrost.publish.dryRun`, any Maven publish task in any project that still points at a remote repository fails before it uploads.

### Finish a release

A release goes out to every platform it has a token for, and skips the others with a warning. When a token is missing, or an upload fails halfway, fix that and run the same command again from the same commit. It uploads only what is missing:

| Platform | How it finds what is already there |
|---|---|
| Modrinth | A version with the same version number and file name. In a draft project, this needs a token that can read versions and projects. |
| CurseForge | The release and file name, first in `polyfrost/curseforge-uploads.txt` in the Gradle user home, then among the newest 50 files on curseforge.com, alphas included. CurseForge hides a file until it's approved, so only the machine that uploaded it can tell before that. |
| GitHub | The release for the tag, then the file names in it. |
| Maven | The version in `maven-metadata.xml`. Snapshots always upload. |

- To upload a file to CurseForge again, for example after it was rejected, remove its line from `curseforge-uploads.txt`.
- A CurseForge file without the version in its name is only looked up in `curseforge-uploads.txt`, because the site's list can't tell it from the file of another release.
- When the check itself isn't possible, because curseforge.com can't be read or Modrinth hides a draft project from the token, the build warns and uploads the file.
- When a mod's jar reached CurseForge but its sources jar failed, the jar counts as missing until it's approved. Check the project's file list before running again.
- When a GitHub upload broke off between or during a node's two files, delete that node's files from the release before running again. GitHub refuses a file name it already has.

## Beta builds

A beta build is a private build for testers. It can never be released.

Turn it on with `-Ppolyfrost.beta=true` or the environment variable `POLYFROST_BETA=true` (`ACME_BETA=true` with `polyfrost.namespace=acme`, see [Property namespace](tasks.md#property-namespace)). The Gradle property wins when both are set, and only `true` counts.

- The version becomes `<mod.version>-beta`, a semver pre-release. It appears in the jar name, `fabric.mod.json`, and `mods.toml`. Crash reports show it too. The changelog and tag tasks keep using the plain `mod.version`.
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
