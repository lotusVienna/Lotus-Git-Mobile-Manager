# LGM Plugin System 2.0 — v1.1 foundation

## Plugin manifest

Every plugin uses a stable reverse-domain `id`, Semantic Versioning, and an explicit
LGM Core compatibility range. Dependencies are declared by plugin ID and version range.
Permissions are declared before enablement and require explicit user approval.

Example `plugin.json`:

```json
{
  "id": "com.example.lgm.notes",
  "name": "Notes Plugin",
  "version": "1.0.0",
  "author": "Example",
  "description": "Example feature module",
  "minCoreVersion": "1.1.0",
  "dependencies": [],
  "permissions": ["file.import"]
}
```

## Implemented in this foundation

- Plugin API v2 manifest and lifecycle contract
- SemVer parsing and simple comparator ranges (`*`, `=`, `>`, `>=`, `<`, `<=`)
- Core version compatibility checks
- Required dependency presence, version, and enabled-state checks
- Enable/disable lifecycle with persisted enabled state
- Dependant plugins are disabled before a dependency
- Per-plugin permission grants and revocation
- Per-plugin JSON configuration storage
- Plugin package ZIP manifest validation (ID, version, core compatibility)

## Security boundary / current limitation

This release executes only trusted modules compiled into the LGM host app. A ZIP package
is validated as metadata only; it is **not** dynamically loaded or installed as executable
code. This is intentional: arbitrary DEX loading is unsafe. The next runtime milestone
must define signed standalone Android plugin APKs, signature/identity verification,
explicit Android package installation, and a bound Service/AIDL-style IPC contract.
Plugin-specific updates must verify the publisher signature and package hash before install.

Built-in plugins cannot be uninstalled. External package installation, executable isolated
runtime, automatic plugin updates, dependency download resolution, and a remote plugin
catalog are not yet shipped by this foundation.
