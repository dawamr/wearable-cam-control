# Versi, folder Artifacts, dan Makefile rilis: Rencana Implementasi
> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.
**Goal:** One source of version (`version.properties`), all APKs in `Artifacts/`, and one Makefile entry for every release command.
**Spec:** `docs/superpowers/specs/2026-12-23-release-makefile-design.md` (Indonesian)
## Global Constraints
- Build only through `./scripts/gw`. GNU Make 3.81, no new dependencies.
- Never read, print, or copy `~/.android-signing/release.properties`; only Gradle reads it.
- No push, no real tag in the real repo, no `make publish` for real, nothing on GitHub.
- Comments in Indonesian, like the existing code. Commit on `setup-m0`.
## Tasks
- [ ] 1. `version.properties` (`VERSION=0.1.0`) at root; both app modules read it: `versionName` = VERSION, `versionCode` = mayor*10000+minor*100+patch. Missing or malformed file fails the build with a clear message.
- [ ] 2. `scripts/release.sh` (or several small scripts) with the logic: version read/bump, refusals (dirty tree, existing tag, missing key), release build, `apksigner` verification (both APKs signed, fingerprint matches README), copy to `Artifacts/release/v<versi>/`, `SHA256SUMS`, commit bump + annotated tag; failure at any step restores `version.properties`, no commit, no tag. `publish` subcommand: refuse when tag/APK missing, checksum mismatch, or tagged commit not on `origin/main`; then `git push origin v<versi>` and `gh release create v<versi> --draft`.
- [ ] 3. `Makefile` with targets: `help` (default), `version`, `debug`, `check`, `release [BUMP=...]`, `publish`, `clean-artifacts`. `Artifacts/` in `.gitignore`.
- [ ] 4. Script tests in a temporary repo with a fake build: version math, every refusal, restore after a failed step.
- [ ] 5. Real `make debug`. Real `make release BUMP=patch` in a temporary clone up to verified signed APKs, then delete the clone. Full `make check`. No install on devices.
- [ ] 6. Update `README.md`, `CLAUDE.md`, `.gitignore` as needed. Review the diff fresh. Commit on `setup-m0`.
