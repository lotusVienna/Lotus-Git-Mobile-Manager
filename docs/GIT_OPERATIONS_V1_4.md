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
