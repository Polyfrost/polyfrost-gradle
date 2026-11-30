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
| `all-branches` | `false` | Builds pushes to every branch. Off, a push builds only on the default branch. |
| `timeout-minutes` | `60` | Time limit for each node job. |

Jobs:

| Job | Runs |
|---|---|
| `versions` | `./gradlew printVersions` to build the matrix. Fails with an error annotation when the output is not a non-empty JSON array. 20 minute limit. |
| `node` | Per node: `writeProblemMatcher`, then `./gradlew --continue ":<node>:polyCheckNode" ":<node>:build"`, then `prodSmokeTest` when enabled. Uploads the jars (without the sources and dev jars) as `jars-<node>`, and the summary and SARIF as `polyfrost-report-<node>`. When the smoke test fails, its logs go up as `smoke-logs-<node>`. |
| `bundle` | Merges every node's jars into one artifact named after the repository, with `-beta` for beta builds. It runs even when some nodes failed. 10 minute limit. |
| `source` | `writeProblemMatcher`, then `./gradlew --continue polyCheckSource` with full git history, so `changelogLint` sees the tags and `changelogRequireEntry` sees the base branch. Uploads the summary, the SARIF and the import reports as `polyfrost-report-source`. 30 minute limit. |

All jobs that run Gradle install JDK 21 and 25 (Temurin) and use `gradle/actions/setup-gradle`, which validates the Gradle wrapper and only writes its cache from the default branch. The workflow sets `POLYFROST_BETA` from the `beta` input. GitHub sets `CI=true`, so `polyCheckReport` covers every node, and `GITHUB_ACTIONS=true`, so it prints annotations. The SARIF upload does not fail the job, so a repo without code scanning still passes.

## This repo

`.github/workflows/build.yml` runs on pull requests and on pushes to `main`.

- `lint` runs actionlint (with shellcheck) over every workflow, the reusable one included.
- `build` builds and tests `annotations`, `mixin-lint` and `plugin` with JDK 21 and 25 installed, publishing the first two to `mavenLocal` on the way. When it fails, it uploads the test reports as `test-reports`.
- `publish` runs on pushes to `main` once both pass. It publishes all three to `polyfrostSnapshots` with the `POLYFROST_REPO_USERNAME` and `POLYFROST_REPO_TOKEN` secrets, but only while `VERSION` ends in `-SNAPSHOT`.

`.github/dependabot.yml` opens one grouped pull request a week for the actions and one for the Gradle dependencies and wrappers of all four builds. The versions in `catalog.toml` are not covered, because Dependabot cannot read them.
