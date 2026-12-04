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


## Version 1.0.7 icon update

The LGM wordmark is now a flat, shadow-free mark sized to approximately 80% of the legacy icon canvas width, matching the broad wordmark proportion of the supplied ComicBox icon. The adaptive foreground uses a smaller safe-zone version. The default local build version is 1.0.7; GitHub Actions still assigns automatic build numbers and release tags.
