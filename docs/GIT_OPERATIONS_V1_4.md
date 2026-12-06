# LGM v1.4 — Local Git Status, Diff and Commit

## Included
- Read local repository status using JGit.
- Show staged additions/changes/deletions, unstaged modifications/deletions, untracked files and conflicts.
- Generate a unified diff preview for staged and unstaged tracked changes (preview is capped at 12,000 characters).
- Stage current working-tree changes and create a local commit with user-editable author name, email and message.
- Commit is local-only. It does not contact GitHub or push data.

## Not included in this milestone
- Fetch, Pull, Push, remote branch tracking, branch creation/switching/deletion, merge/rebase and conflict resolution UI.
- Binary diff rendering. Binary files are represented in the status list but do not have a readable text diff.
- Partial hunk or per-file staging. Commit stages all current changes in the selected repository.

## Device test checklist
1. Open a cloned test repository and select **Git 状态 / Diff** while the working tree is clean.
2. Edit an existing text file and create a new text file using a file editor or another trusted app; refresh the status view.
3. Confirm modified and untracked paths are listed and text diff hunks appear.
4. Create a local commit with a message, author name and email.
5. Reopen status and confirm the working tree is clean.
6. Confirm the commit exists in local history using a Git client or a future LGM history screen. No remote push occurs in this milestone.

## Safety
- Commit is destructive only in the sense that it records the current working tree in local history; it does not discard working files.
- All changes are staged together. Review the status/diff before committing.
- Do not use a repository containing secrets or credentials for test commits.


## LGM v1.4 — GitHub Push add-on

- Add a separate **Push 到 GitHub** action for an already-cloned repository.
- Push uses the encrypted GitHub token from Android Keystore-backed TokenVault.
- Only the current local branch is pushed to the same branch on `origin`.
- Force push is explicitly disabled; non-fast-forward updates are rejected.
- Only HTTPS/SSH GitHub `origin` URLs are accepted.
- Fine-grained GitHub tokens need repository **Contents: Read and write** permission (Metadata: Read-only is also required).
- Push does not create a commit. Commit first, then Push.
- Fetch/Pull and conflict-resolution UI are not included yet. If the remote branch has commits not present locally, GitHub will reject the push; sync using another Git client until Fetch/Pull is implemented.

### Device test checklist
1. Use a disposable test repository or a new test branch, not the primary `main` branch.
2. Confirm the GitHub token has Contents: Read and write for that repository.
3. Edit a harmless text file and create a local Commit.
4. Open **Push 到 GitHub**, verify repository and branch, then confirm.
5. Check the same branch on GitHub and confirm the commit appears.
6. Confirm no other branch was pushed and no force update occurred.
7. Repeat with a read-only token and confirm the app reports a permission error without losing the local commit.
