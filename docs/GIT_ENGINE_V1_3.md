# LGM Git Engine 1.3

## Implemented

- Clone GitHub HTTPS repositories into the app-private `files/git-repositories` directory.
- Discover locally cloned repositories and show the current branch.
- Read Git status: staged, modified/missing, untracked files and local branches.
- Fetch from `origin`.
- Pull from the configured upstream branch.
- Commit all current working-tree changes with a user-supplied message.
- Push the current branch to the matching `origin` branch.
- Create a local branch and switch to it.
- Switch existing local branches only when the working tree is clean.
- Use the existing encrypted GitHub token vault as the HTTPS credential source.

## Storage and safety

Repositories are stored under the app-private files directory. They are not written to shared storage and are removed if the app is uninstalled or its data is cleared. Export/backup and Android Storage Access Framework support are future work.

Commit stages all changes (`git add .`) before creating the commit. Review the repository status before committing. Push is limited to the current branch and is not force-pushed. Branch switching is blocked when there are uncommitted changes. Pull uses the repository's configured upstream and may report a merge conflict; conflict-resolution UI is not included yet.

## Current limitations

- HTTPS GitHub remotes only; SSH keys and SSH transport are not included.
- No interactive merge-conflict resolver yet.
- No file editor, diff viewer, cherry-pick, rebase, tag management or submodule UI yet.
- Large repositories may take time and use significant phone storage; progress/cancellation UI is future work.
- The first implementation needs cloud CI and real-device verification before it can be considered production-tested.
