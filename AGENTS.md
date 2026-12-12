# Harness Pocket: project instructions

This repository is a private Android fork of DSH Mobile. Keep ordinary chat, file uploads, approvals, and authentication compatible with the upstream Harness protocol. Prefer Kotlin/Compose components and derived state over additional runtime frameworks.

## UI change workflow

- For runtime visual settings, return a single `harness-ui` JSON proposal via the app's Interface editor. Do not write to device preferences yourself. Preserve the explicit review/apply/rollback flow.
- For a new component, work from the owner-approved base in an isolated branch. Default source scope: `app/src/main/java/com/labteto/dshmobile/ui/pocket/` except the layout store. Ask before changing any other surface or protected file. Keep app identity, manifest, networking/auth, storage, plugins' approvals, build configuration, CI, existing tests and signing unchanged.
- Create a commit and let the owner review the exact patch produced by `tools/pocket/candidate.py`. Do not modify the stable branch, publish, push, sign a release or install anything. Use `tools/pocket/test-preview.sh` in a clean build environment only for a trusted patch hash supplied by the owner.
- Native changes can execute code. A permitted path is not a security review. Local layout proposals are deliberately data-only, with no executable content and no mechanism to expand permissions.
- Run the tests listed in `README-POCKET.ru.md` and report commands, results, and what was not tested. No claim of device verification without an actual test run.
