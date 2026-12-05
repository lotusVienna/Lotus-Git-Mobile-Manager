# LGM automatic build, versioning and release

## Automatic publishing

LGM follows the run-number publishing pattern used by the supplied Xiaozhangben project.

Whenever code is pushed to `main`/`master` (except Markdown and `docs/**`-only changes), or the workflow is started manually:

1. GitHub Actions reads its automatically increasing `github.run_number`.
2. Android `versionCode` is set to that number.
3. Android `versionName` becomes `1.0.<run_number>`.
4. The release APK is signed with the configured keystore.
5. GitHub Release `v<run_number>` is created automatically.
6. The APK and `.sha256` checksum file are uploaded.
7. Release notes include machine-readable `LGM_VERSION_NAME` and `LGM_SHA256` values for the in-app updater.

Example: workflow run number `30` produces versionName `1.0.30`, versionCode `30`, and GitHub Release tag `v30`.

No manual version editing and no manual Git tag creation are required. The workflow run number may skip numbers if a run is cancelled or fails; this is normal. A failed run does not publish a Release.

## One-time signing setup

The same four GitHub Actions repository secrets used by the existing LGM release configuration are required:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

The Base64 value must decode to the same keystore file, and the alias/passwords must match that keystore. Keep the original keystore and passwords backed up securely. Every release must use the same signing certificate for in-place Android updates.

If reusing a signing key from another app, confirm that it is the exact same keystore and alias, not merely secrets with matching names. Sharing a key couples the security of those apps.

## How to publish

Normal workflow:

1. Commit and push code to `main`.
2. Open **Actions → LGM Android Build and Release**.
3. Wait for the run to complete.
4. Open **Releases** and verify that the new `LGM 1.0.N` release contains:
   - `LGM-1.0.N.apk`
   - `LGM-1.0.N.apk.sha256`

You can also use **Run workflow** to publish manually. Both paths use the same automatic run number. Do not manually create tags; the workflow creates `vN`.

## In-app updater

The updater queries the latest GitHub Release, reads `LGM_VERSION_NAME` and `LGM_SHA256` from its release notes (or uses GitHub's asset digest when available), downloads the APK, verifies SHA-256, and opens the Android package installer. Android still requires the user to confirm installation; ordinary apps cannot silently install updates.

The first signed release may require uninstalling an earlier debug-signed APK if its signing certificate differs. Back up app data first.


## Update installation UX

After a verified APK download, LGM now immediately opens the Android package installer when install permission is already granted. If permission is missing, it opens the relevant Android settings flow; after returning with permission enabled, it automatically launches the installer. A persistent install button remains inside the update card as a fallback. The main page is vertically scrollable, and machine-readable version/hash lines are hidden from the user-facing release notes.


## LGM launcher icon alignment

The launcher artwork uses a centered optical composition with a compact wordmark, subtle raised extrusion and a soft contact shadow. Legacy density assets and adaptive foreground assets are generated separately to respect Android's adaptive-icon safe zone. The round legacy icon uses a circular mask.


## LGM icon optical positioning (v1.0.10 source revision)

The wordmark retains its previous size. The complete logo artwork is shifted slightly downward to center the LGM letters as the primary visual element; the three lower-right speed strokes remain present and are not used to determine the optical center.


## LGM V1.0.11 icon

Updated launcher artwork to the approved solid-purple background with white LGM wordmark and the three lower-right slashes retained. The legacy density icons use the full-size artwork; the adaptive foreground is scaled into Android's safe zone. No updater or release workflow behavior was changed.


## LGM icon alignment update

The LGM wordmark has been slightly reduced and centered horizontally and vertically as the primary visual element. The three lower-right slashes remain as secondary decoration and do not affect the wordmark centering. Solid purple background retained.


## Icon refinement

Updated LGM launcher artwork with a slightly smaller, visually centered wordmark and retained the three lower-right diagonal slashes. The purple background remains solid. Both legacy density launcher assets and Android adaptive icon foreground/background were refreshed. Automatic GitHub Actions versioning, signing, Release publishing, and in-app update code were left unchanged.
