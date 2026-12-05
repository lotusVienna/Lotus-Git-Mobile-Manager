# GitHub Integration — v1.2

## Implemented

1. Personal Access Token input and validation using GitHub `GET /user`.
2. Token encryption at rest using AES/GCM/NoPadding and an AES key generated in Android Keystore.
3. Token replacement and disconnect.
4. Account identity and public/private repository counts.
5. Repository listing through `GET /user/repos` with pagination (up to 1,000 results).
6. Local search by repository full name and description.
7. Open repository page in the system browser.

## Token security

- Token is not written to PluginManager JSON configuration.
- Token is not logged.
- Only ciphertext and the random GCM IV are stored in app-private SharedPreferences.
- AES key remains in Android Keystore.
- Android app backup is disabled so encrypted token preferences are not restored without their device-bound key.

## Fine-grained PAT guidance

Use the narrowest repository selection and grant Metadata: Read-only for repository discovery. Organization policy may require approval. Do not paste a token into issue reports or screenshots.

## Not implemented yet

Native Git clone/fetch/pull/commit/push, local repository file management, branches, diff/merge/conflict handling, and GitHub write operations. These require the next Git engine stage and explicit permission/error handling.
