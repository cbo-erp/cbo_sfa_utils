---
name: project-local-brain
description: >-
  Enforce strictly project-local .agents/brain/ storage and zero global
  ~/.gemini/antigravity/brain/ or stray screenshot persistence in this project.
---

# Project-Local Brain Storage (`cbo/cbo_sfa_utils`)

1. Store **all** session brain files, plans, reports, logs, and temporary scratch files strictly inside `./.agents/brain/<YYYY-MM-DD_HH-mm>_<Thread-Name>/` (with `latest` symlink if used).
2. **Never** write artifacts, plans, scratch files, or screenshots to `~/.gemini/antigravity/brain/` (always omit `ArtifactMetadata` on `write_file`).
3. **Zero Persistent Screenshots**: Prefer `snapshot_ui` / text dumps; pass `projectPath` to any screenshot tool and delete temporary `.png` files from host and `/sdcard/` after inspection.
