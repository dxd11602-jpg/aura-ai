# CI and quality gates

## What runs on every pull request

| Check | Workflow | What it proves |
|---|---|---|
| Android build | `.github/workflows/android-build.yml` | App compiles, unit tests pass, debug APK builds |
| Server tests | `.github/workflows/server-tests.yml` | `npm test` in `server/` |
| Python tests | `.github/workflows/python-tests.yml` | `agent-core` unit tests |

Android lint (`lintDebug`) runs as part of the cloud verification build
and should be added to the Android workflow job when workflow files are
next edited (the Muse GitHub App cannot push `.github/workflows/*` —
it lacks the `workflows` permission — so that one-line change is made
from the GitHub web editor: add `lintDebug` to the Gradle command).

## Preventing merges of failed builds (one-time, owner)

GitHub → repository → Settings → Branches → Add branch protection rule:

- Branch name pattern: `main`
- Require a pull request before merging
- Require status checks to pass before merging, and select:
  Android build, Server tests, Python tests
- Require branches to be up to date before merging
- Do not allow bypassing the above settings

With that on, a red check physically blocks the merge button.

## Releases never publish a debug APK

`.github/workflows/release.yml` is manual-only, fails fast when the
`RELEASE_*` signing secrets are missing, builds `assembleRelease`
(minified, resource-shrunk) and publishes that signed APK with its
SHA-256. There is no path that uploads a debug build as a release.

## Temporary cloud build

While GitHub Actions runners were unavailable, verification used a
Vercel cloud build (`server/cloud-build-apk.sh`) on `task*` branches:
unit tests, debug APK, androidTest compile, lint, and on `final*`
branches the release APK. Once Actions runs reliably again, delete
`server/cloud-build-apk.sh`, the `buildCommand`/`outputDirectory` keys
in `server/vercel.json`, and this section.
