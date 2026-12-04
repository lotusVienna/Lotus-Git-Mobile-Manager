# LGM automated build and release

## What happens automatically

- A push to `main` or `master` builds a **debug APK** and stores it in Actions Artifacts for 14 days.
- Pushing a version tag such as `v1.0.2` starts the **release pipeline**.
- The release pipeline builds a **signed release APK**, calculates its SHA-256 checksum, creates a GitHub Release, and uploads both files.
- LGM's in-app updater reads the latest published GitHub Release and downloads its APK asset.

## One-time signing setup (required before the first release)

Android requires every update to use the same signing certificate as the installed app. Keep the keystore and its passwords private and make a secure offline backup. If the keystore is lost, users generally cannot install updates over the existing app.

Create a PKCS#12 keystore once on a trusted computer with JDK `keytool`:

```powershell
keytool -genkeypair -v -keystore lgm-release-key.p12 -storetype PKCS12 -alias lgm -keyalg RSA -keysize 2048 -validity 10000
```

Convert the keystore file to Base64 in PowerShell and copy the result:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes(".\\lgm-release-key.p12")) | Set-Clipboard
```

In the GitHub repository, open **Settings → Secrets and variables → Actions → New repository secret** and add these four secrets:

| Secret name | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 text copied from the command above |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password chosen during key creation |
| `ANDROID_KEY_ALIAS` | `lgm` |
| `ANDROID_KEY_PASSWORD` | Key password chosen during key creation |

Never commit the `.p12` keystore or passwords into the repository or include them in a source ZIP.

> Important: if an APK is already installed on a phone, the release signing key must match that APK's signing certificate for an in-place update. The earlier cloud-built debug APK was signed with an ephemeral runner debug key, so the first signed release may require uninstalling that debug APK before installing the first signed LGM release. Back up any app data first.

## Publish a version

1. Update source code and commit it to `main`.
2. Create and push a new tag, for example:

```bash
git tag v1.0.2
git push origin v1.0.2
```

3. GitHub Actions automatically builds the signed APK and creates the Release.
4. Open **Releases** and verify that `LGM-1.0.2.apk` and its `.sha256` file are attached.

The workflow derives the Android `versionName` from the tag. It calculates `versionCode` as:

`major × 1,000,000 + minor × 1,000 + patch`

Use strictly increasing `vMAJOR.MINOR.PATCH` tags. Do not reuse a published tag.

## Notes

- The workflow does not silently install updates. Android displays its package installer and requires the user to confirm.
- GitHub Actions needs repository `contents: write` permission to publish Releases.
- Do not upload debug APKs as production Release assets.
