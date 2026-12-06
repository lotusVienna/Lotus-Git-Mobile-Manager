# LGM (Lotus GitHub Manager)

Android modular Git management app scaffold. Version: `1.0.0`.

## Included in V1.0.0

- Jetpack Compose application shell
- Home, Repositories, Plugin Center and Settings pages
- `core:plugin-api` module and plugin lifecycle interface
- Built-in plugin registry with enable/disable
- GitHub Releases update checker
- APK download and optional SHA-256 digest verification
- Android package installer handoff using FileProvider

## Requirements

- Cloud build via GitHub Actions (no Android Studio required locally).
- GitHub repository: `lotusVienna/Lotus-Git-Mobile-Manager`
- GitHub Actions provisions JDK 17 and Android SDK Platform 35 automatically.

You can also build locally with JDK 17, Android SDK Platform 35 and Gradle 8.9.

## Configure update repository

Edit `app/build.gradle.kts`:

```kotlin
buildConfigField("String", "GITHUB_OWNER", "\"lotusVienna\"")
buildConfigField("String", "GITHUB_REPO", "\"Lotus-Git-Mobile-Manager\"")
```

Publish a GitHub Release with a version tag such as `v1.0.1` and attach the signed APK.
The updater reads the latest public GitHub Release and selects the first `.apk` asset.

GitHub's release asset `digest` field is used for SHA-256 verification when provided.
If GitHub does not provide a digest, the app currently proceeds without digest verification.
For production, publish a signed checksum manifest and require verification.

## Important Android update behavior

Android does not permit an ordinary third-party application to silently replace itself.
This app downloads the APK and opens the system package installer. The user must confirm.
On Android 8+, the user may need to allow installing unknown apps for LGM.

The APK used for an update must:
- use the same `applicationId`
- be signed with the same signing key as the installed app
- have a higher `versionCode`

Never lose the release signing keystore. If the signing key changes, Android will reject in-place updates.

## Current limitations

- Git operations are not implemented yet; Repositories is a framework page.
- Plugin API and built-in plugin registration are implemented, but third-party downloadable code execution is intentionally not enabled.
- Plugin packages, signature verification, permission sandboxing and rollback are planned for later versions.
- GitHub updater currently targets a public repository and the latest Release.

## Suggested next milestone: V1.1

- Plugin catalog JSON and signed plugin metadata
- Plugin package install/update/uninstall
- Persistent plugin enable/disable state
- Git engine integration (JGit)
- GitHub authentication using Android Keystore-backed encrypted storage


## Automated GitHub Releases

Push a semantic version tag such as `v1.0.2` to trigger a signed APK build and automatic GitHub Release. One-time GitHub signing secrets are required first. See [docs/RELEASE_AND_UPDATE.md](docs/RELEASE_AND_UPDATE.md).


## Plugin System 2.0 (v1.1 foundation)

See [Plugin System 2.0](docs/PLUGIN_SYSTEM_V2.md) for the plugin manifest standard,
Semantic Versioning, dependency checks, lifecycle persistence, permission grants,
per-plugin configuration, and the current security boundary.

## LGM v1.2 — GitHub account and repository browser

- Connect a GitHub account with a Personal Access Token (PAT).
- Validate the token against `GET /user` before saving it.
- Store the token encrypted with AES-GCM; the AES key is generated and held by Android Keystore.
- Restore the saved connection and list repositories available to the authenticated user (including repositories shared through collaboration or organization membership, subject to token permissions).
- Search repositories by full name or description and open the repository on GitHub.

### Token permissions

Prefer a fine-grained PAT restricted to the repositories you need. Grant repository **Metadata: Read-only** to list repositories. Organization repositories may also require organization approval or membership authorization. Do not share your token or commit it to source control.

### v1.2 scope boundary

This release implements GitHub authentication and repository discovery. It does **not** yet implement native Git clone/fetch/pull/commit/push, local working-tree management, branch operations, or conflict resolution. Opening a repository in GitHub is not a substitute for those Git operations; those are the next development stage.


## LGM 1.3.30 development update

- Replaced the nested plugin `LazyColumn` with a normal `Column` inside the page's single scroll container to avoid Compose unbounded-height crashes.
- Added real Git working-copy cloning with JGit; repositories are stored under the app-private `files/repositories/` directory.
- Added local repository path display, file listing, and ZIP export through Android's document picker.
- Normalized nullable GitHub profile names, repository descriptions, and default branch values to avoid displaying the literal `null`.
- Kept the existing launcher icon resources unchanged.

A fine-grained GitHub token needs Metadata: Read and Contents: Read-only access for the selected repositories to clone them.


## LGM v1.4.0 — Local Git Commit & Diff

- Inspect local Git working-tree status (staged, modified, deleted, untracked, conflicts).
- Preview unified diffs for staged and unstaged changes.
- Create local commits with an editable author name, email and commit message.
- Commit operations are local only; Push/Pull/Fetch and branch management are not included in this milestone.


### Git Push
LGM can push the current local branch to the matching `origin` branch using the saved GitHub token. The token must have repository Contents: Read and write permission. Push never force-updates a branch. Fetch/Pull are not included yet.
