# CI

## Mods: reusable workflow

`.github/workflows/mod-ci.yml` is a reusable workflow. A mod's whole build workflow is a call to it:

```yaml
name: Build

on:
  push:
  pull_request:
  workflow_dispatch:

permissions:
  contents: read
  security-events: write

concurrency:
  group: ${{ github.workflow }}-${{ github.head_ref || github.ref }}
  cancel-in-progress: true

jobs:
  ci:
    uses: Polyfrost/polyfrost-gradle/.github/workflows/mod-ci.yml@v1
    with:
      smoke-test: true
```

- Pin `@v1`, not `@main`. `v1` only moves to changes that keep working for every caller, and a breaking change gets `v2`.
- The node matrix comes from `printVersions`, so it always matches `settings.gradle.kts`, NeoForge and Forge nodes included.
- A push builds only on the default branch, because every other branch is built through its pull request. Set `all-branches: true` to build pushes everywhere.
- Drop `security-events: write` and set `upload-sarif: false` in a repo without code scanning. The workflow cannot ask for more permissions than the caller grants.

| Input | Default | Meaning |
|---|---|---|
| `smoke-test` | `false` | Also runs `prodSmokeTest` under xvfb on every Fabric, Ornithe and Forge node. |
| `upload-sarif` | `true` | Uploads `build/polyfrost/polyfrost.sarif` to GitHub code scanning. Needs `security-events: write` from the caller. |
| `beta` | `false` | Builds [beta builds](releasing.md#beta-builds), uploaded as `beta-jars-<node>`. |
| `namespace` | `''` | The mod's `polyfrost.namespace`. Leave it empty for Polyfrost mods. See [Mods with a property namespace](#mods-with-a-property-namespace). |
| `all-branches` | `false` | Builds pushes to every branch. Off, a push builds only on the default branch. |
| `timeout-minutes` | `60` | Time limit for each node job. |

Jobs:

| Job | Runs |
|---|---|
| `versions` | `./gradlew printVersions` to build the matrix. Fails with an error annotation when the output is not a non-empty JSON array. Then checks the `namespace` input against `gradle.properties` and picks the beta variable. 20 minute limit. |
| `node` | Per node: `writeProblemMatcher`, then `./gradlew --continue ":<node>:polyCheckNode" ":<node>:build"`, then, when enabled, `downloadAssets` with up to two retries and `prodSmokeTest`, with Mesa's EGL installed and `SDL_VIDEO_FORCE_EGL=1`, so Pylon can set vsync under xvfb. Uploads the jars (without the sources and dev jars) as `jars-<node>`, and the summary and SARIF as `polyfrost-report-<node>`. When the smoke test fails, its logs and crash reports go up as `smoke-logs-<node>`. |
| `bundle` | Merges every node's jars into one artifact named after the repository, with `-beta` for beta builds. It runs even when some nodes failed. 10 minute limit. |
| `source` | `writeProblemMatcher`, then `./gradlew --continue polyCheckSource` with full git history, so `changelogLint` sees the tags and `changelogRequireEntry` sees the base branch. It gets the current pull request description in `PULL_REQUEST_DESCRIPTION`, for a `Changelog skipped: <reason>` line; a workflow of your own has to set that itself. Uploads the summary, the SARIF and the import reports as `polyfrost-report-source`. 30 minute limit. |

All jobs that run Gradle install JDK 21 and 25 (Temurin) and use `gradle/actions/setup-gradle`, which validates the Gradle wrapper and only writes its cache from the default branch. The `node` and `source` jobs set the beta variable (`POLYFROST_BETA`, or the namespaced one) from the `beta` input. GitHub sets `CI=true`, so `polyCheckReport` covers every node, and `GITHUB_ACTIONS=true`, so it prints annotations. Both jobs set `POLYFROST_SARIF_CATEGORY` (`polyfrost-<node>` or `polyfrost-source`), so `polyCheckReport` gives each SARIF run its own code scanning category under it, as GitHub rejects several runs in one upload that share a category. The SARIF upload does not fail the job, so a repo without code scanning still passes.

### Mods with a property namespace

A mod with a [property namespace](tasks.md#property-namespace) reads `<NAMESPACE>_BETA` instead of `POLYFROST_BETA`, so the workflow has to know the namespace. Pass the same value as in the mod's `gradle.properties`:

```properties
# gradle.properties
polyfrost.namespace=acme
```

```yaml
jobs:
  ci:
    uses: Polyfrost/polyfrost-gradle/.github/workflows/mod-ci.yml@v1
    with:
      namespace: acme
      beta: ${{ github.event_name == 'workflow_dispatch' }}
```

- The `versions` job reads the last `polyfrost.namespace` line of `gradle.properties` and fails with an error annotation when it differs from the `namespace` input. An unset key, an empty value and `polyfrost` all mean no namespace. This way a `beta` input never goes unread.
- The `node` and `source` jobs then set `ACME_BETA` to the `beta` input. The variable name follows the plugin: the namespace upper-cased, with every other character turned into `_`, so `my-org.mods` sets `MY_ORG_MODS_BETA`.
- The workflow never sets `POLYFROST_BETA` for a namespaced mod. The workflow never publishes, so it needs no tokens.

## This repo

`.github/workflows/build.yml` runs on pull requests and on pushes to `main` and `dev`.

- `lint` runs actionlint (with shellcheck) over every workflow, the reusable one included.
- `build` builds and tests `annotations`, `mixin-lint`, `mixin-plugin` and `plugin` with JDK 21 and 25 installed, publishing the first three to `mavenLocal` on the way. When it fails, it uploads the test reports as `test-reports`.

Nothing is published from CI. Publish by hand, as in [Building this repo](README.md#building-this-repo).

`.github/dependabot.yml` opens one grouped pull request a week for the actions and one for the Gradle dependencies and wrappers of all four builds. The versions in `catalog.toml` are not covered, because Dependabot cannot read them.
