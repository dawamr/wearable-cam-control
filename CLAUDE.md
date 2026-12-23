# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Current state

Wiring stages 1 to 4 are in: the v0.1 UI runs on the real camera app, with code pairing (one watch, up to two phones), heartbeat, automatic reconnect, Wi-Fi/Bluetooth switching, photo with an optional 3 s timer, video start/stop, Photo/Video/Portrait, zoom presets and manual shutter calibration. The UI polish (2026-12-23: controls at the edge of the watch with one state ring, one message when the camera cannot be used, one status and one main button on the phone) passes tests and lint and is mostly accepted on the Meizu and SM-L300; the accessibility-off message, Bluetooth preview fps and the collapsed zoom panel are not (`docs/ui-polish-results.md`). The M0 spike code is gone. Stage 2 device acceptance is only partly written up (`docs/stage2-results.md`), and stages 3 and 4 are accepted on devices partly by measurement and partly on the owner's word only (`docs/stage34-results.md`). Plans are in `docs/superpowers/plans/`, specs in `docs/superpowers/specs/`, and progress is tracked in Beads.

```bash
./scripts/gw assembleDebug                                           # both debug APKs
./scripts/gw testDebugUnitTest :shared:protocol:test                 # all unit tests
./scripts/gw :shared:protocol:test --tests '*FrameCodecTest'         # one test class
./scripts/gw ktlintCheck detekt --max-workers=1 --no-parallel        # lint (parallel ktlint workers crashed with SIGSEGV)
./scripts/gw lintDebug                                                # Android lint: API level and resource errors
```
Release commands live in the Makefile (`make help`): version from `version.properties` at the repo root (the only source; `versionCode` = mayor*10000 + minor*100 + patch), debug APKs into `Artifacts/debug/`, and `make release BUMP=patch|minor|major` / `make publish` drive `scripts/release.sh` (refusals and restore on failure included). `scripts/test-release.sh` tests that script in a temp repo with fake builds. Never read or print `~/.android-signing/release.properties`; only Gradle does.

In debug builds, open any UI state on fake data with `--es scene <name>` on `.ui.MainActivity` (watch: `.wear.ui.MainActivity`). `:shared:design` holds colors and sizes. It also holds the launcher icon both apps use (`mipmap-anydpi/ic_launcher.xml`, one mark with real holes so it doubles as the themed icon). The phone app uses Hilt; `kotlin-metadata-jvm` is on the processor path because Hilt 2.61 cannot read Kotlin 2.5 metadata by itself.

The watch always starts on Bluetooth: the phone answers with its Wi-Fi address, the watch moves video and control to TCP (47800/47801) if it can, and then closes the Bluetooth control channel, because Bluetooth traffic stalled the Wi-Fi preview. While on Bluetooth it retries Wi-Fi every 30 s.

Protocol v5 (`Auth`, `Handshake`, `LineSigner`, `FrameCipher`): pairing gives a 256-bit key over a Bluetooth channel open only while the phone's pairing screen shows; every connection then proves the key both ways and every control line is signed. There is no shared fixed token. Preview frames are AES-256-GCM with a key derived from each video connection's session key and a counter nonce; the plaintext `FrameCodec` read and write are internal to `:shared:protocol`. Control lines are signed but readable. The phone's TCP ports serve only connections that arrived on a `wlan` address, an unproven peer is dropped after 5 s and at most 4 wait per port (`LinkServer`), and frames leave the phone only while a known camera package owns the window with input focus (`FrameGate`, polled every 100 ms, closed until proven; it closes at once and opens only after 500 ms). The active window is not enough: during the gesture to recent apps it stays the camera while other apps' cards are on screen. Keys are excluded from cloud backup and device transfer. Both sides ping every 1.5 s and drop after 4.5 s of silence; the phone starts that timer at the watch's first ping, because the watch is silent while it tries Wi-Fi.

The phone owns the camera state: it reads the camera app's accessibility tree every 500 ms while a watch is connected and pushes one `Camera` message on change, and again after every command; a closed camera is reported only when two reads agree (accessibility off at once). The watch only displays it. The phone remembers the last full lens list per mode, because the Flyme zoom panel collapses to one chip when left alone; a lens that still cannot be reached answers `lens_hidden` and the list is forgotten. Reopening that panel by tapping the lone chip is built but off (`CameraControls.revealByChip`) until it is proven on the Meizu. Watch taps are commands with an id, run once, never resent after a lost link, and answered after the phone sees the result in the camera (2.5 s, the watch waits 4 s). Record is explicit start/stop, not a toggle; a running camera clock also counts as recording, and a screen with neither a mode root nor a shutter reports "unreadable", not "stopped". The service needs `flagIncludeNotImportantViews` (Flyme's mode containers are unimportant views) and refuses a tap when another window covers the point. Nothing is read or pressed unless the active window is a known camera package, and WearCam never stops a recording by itself. A calibrated shutter point (stored with the camera window size) wins over the accessibility node. The Oppo profile is shutter-only: it is reported as Photo with no mode or lens list, so the watch hides those controls and shows no REC. `uiautomator dump` unbinds WearCam's accessibility service while it runs.

v0.1 targets two phones: Oppo Find N3 and Meizu 20 Infinity (Flyme camera, shutter must be touched rather than clicked, and the app must be allowed to run in the background). Brand differences live in `CameraProfile` in `:core:camera`; its package list must match `res/xml/shutter_service.xml`.

Release APKs are signed from `~/.android-signing/release.properties` (outside the repo; never read it into output, never commit a keystore). The certificate fingerprint is in `README.md`; the key is not tied to the app ID or name. A release APK cannot be installed over a debug build.

`scripts/gw` runs the wrapper with Android Studio's JDK 21 (the system JDK is 25). `local.properties` (not committed) holds `sdk.dir`.

Install with `adb -s <serial> install -r app-wear/build/outputs/apk/debug/app-wear-debug.apk` (phone: `app-phone/...`). Use the Homebrew `adb` rather than `installDebug`, so the adb server does not change version and drop the wireless watch.

- `docs/PRD.md`: the product and architecture spec (draft v0.1).
- `docs/artefact.html`: companion UI design recommendation, a self-contained page with mockups. Watch screen states are in the `STATES` object and app color tokens in the `TOKENS` array of its script. The CSS variables at the top style the document itself and are not app tokens.

Both are written in Indonesian. App UI strings must ship in Indonesian and English from the start, as separate string resources.

## Product

**WearCam** (package ID `dev.wearcam.remote`, settled 2026-12-23) turns a Galaxy Watch 7 into a live viewfinder and remote for the **stock camera app** on an Oppo Find N3 Fold. MIT, distributed through GitHub Releases (APKs) and the Play Store (AABs, uploaded manually).

The defining constraint: the app never opens the camera. It mirrors the screen while the Oppo camera app runs and presses that app's buttons, so Hasselblad processing and Oppo modes are kept. A CameraX/Camera2 replacement is a non-goal, and neither app needs camera or microphone permission.

Also ruled out: cloud, accounts, analytics/telemetry, any internet traffic; iOS; gallery or editing; burst, RAW, manual controls; Retrofit/Ktor, Firebase, ExoPlayer/Media3, Room, FFmpeg.

## Architecture

Kotlin, Jetpack Compose + Material 3 on the phone, Compose for Wear OS on the watch, MVVM with unidirectional data flow (one immutable `UiState` per screen), Hilt, Coroutines/Flow, DataStore.

```
:app-phone        phone UI, onboarding, calibration, foreground service
:app-wear         watch UI, viewfinder, Tile
:shared:protocol  control messages, stream framing, shared state, protocol version
:core:transport   Wi-Fi/Bluetooth behind a `Transport` interface, pairing, reconnect, heartbeat
:core:media       preview encoder (phone), decoder (watch), quality adaptation
:core:camera      AccessibilityService controller, Oppo camera profile, calibration
```

Add a domain layer only for genuinely complex logic such as the session state machine.

Two paths cross the devices:

- **Video (phone → watch):** MediaProjection → MediaCodec H.264 → Wi-Fi TCP (Bluetooth RFCOMM fallback) → MediaCodec decoder → `SurfaceView`.
- **Control (watch ↔ phone):** small kotlinx.serialization JSON messages over Bluetooth → `SessionManager` → Accessibility controller → stock camera app.

`SessionManager` is the single source of truth on session state, with explicit states on both devices and illegal transitions rejected in one place:

```
Disconnected → Connecting → Connected → Streaming ⇄ Recording
Connecting → Reconnecting → Connected
Streaming → Stopping → Disconnected
```

### Preview hot path

- Frames never pass through Compose, Flow, or a ViewModel. StateFlow carries status only (fps, latency, connection).
- Frame queues are bounded and latest-wins. Stale frames are dropped before decode.
- Baseline AVC, no B-frames, low-latency hint; keyframe on session start and reconnect.
- `TCP_NODELAY`; no per-frame allocation; bitrate and fps adapt to drops and latency.
- The preview is center-cropped for the round screen on the phone side (480×480 Wi-Fi, 360×360 Bluetooth). Watch overlays are drawn above the decoder surface.

### Protocol and control rules

- The handshake negotiates protocol version and proves the pairing token before any command is accepted.
- Every command carries an ID and executes once, so retries cannot fire the shutter twice.
- Video frames have a binary header: sequence number, capture timestamp, keyframe flag, payload length.
- Button-press strategy, in order: accessibility node (text, content description, view id), then calibrated coordinate, then the profile's fallback coordinate.
- Calibration coordinates are normalized 0–1 and stored per fold posture and per screen (cover/inner).
- The AccessibilityService is restricted via `packageNames` to the Oppo camera. Brand specifics live in `CameraProfile`, so another brand means another profile, not new core logic.
- The screen projection dialog must be answered "Entire screen". "A single app" makes ColorOS hide the camera preview, so onboarding warns about it and the app detects sustained black frames.

## UI rules (from `docs/artefact.html`)

- Watch: full-bleed preview with controls floating on scrims; shutter 72dp, side buttons 48dp; important content inside the central 82% of the diameter.
- Phone: a session panel (permissions, pairing, calibration, status), not a second camera. No tab bar.
- Signal Orange `#FF5A1F` is the one action color; red `#FF3B30` means recording only.
- Session state is one ring at the edge (`StateRing` in `:shared:design`); a rotating ring only while no preview runs. Icons are Material Symbols vector drawables, no icon library.
- System fonts; monospace only for numbers and codes. Haptics confirm every important action.

## Scope and unresolved points

MVP (v0.1): token pairing, live preview with Bluetooth fallback, photo shutter, video start/stop, timer, manual shutter calibration, permission onboarding, watch status indicators. Mode switching, zoom presets, tap-to-focus, per-posture calibration, and the Tile are v0.2.

The docs disagree or leave gaps in these places. Raise them when the work reaches one instead of picking silently:

- Heartbeat is every 2 s with 3 misses meaning dead (about 6 s), but FR-10 requires detection in under 5 s.
- Frames older than 250 ms are to be dropped, but the Bluetooth end-to-end latency target is up to 600 ms.
- Latency uses the phone's capture timestamp on the watch; no clock synchronization is specified.
- Settled by the owner (2026-12-22): mode switching and zoom presets ship with stages 3 and 4, not v0.2.
- Settled by the owner (2026-12-22): the timer is off or 3 s only.
- The design page lists group-photo burst under v0.2; the PRD puts burst out of scope.
- "Latest-wins" cannot drop arbitrary encoded H.264 frames. Drop before the encoder; if an encoded frame must go, discard up to the next IDR and request a sync frame.
- PRD §12 says `packageNames` stops the AccessibilityService reading other apps. It only filters events, so check the active window belongs to the camera before any click or tap.
- The design page suggests keeping design tokens in `:shared:protocol` "or a shared theme"; the PRD gives that module protocol concerns only.

PRD §19 holds open questions (minSdk, which is proposed as phone 31 / watch 30, device OS versions). M0 is a technical spike proving H.264 preview over both transports and the Accessibility shutter on real devices; if that fails, the approach is re-evaluated.

<!-- BEGIN BEADS INTEGRATION v:1 profile:minimal hash:cdcea925 -->
## Beads Issue Tracker

This project uses **bd (beads)** for issue tracking. Run `bd prime` to see full workflow context and commands.

### Quick Reference

```bash
bd ready              # Find available work
bd show <id>          # View issue details
bd update <id> --claim  # Claim work
bd close <id>         # Complete work
```

### Rules

- Use `bd` for ALL task tracking — do NOT use TodoWrite, TaskCreate, or markdown TODO lists
- Run `bd prime` for detailed command reference and session close protocol
- Use `bd remember` for durable project facts — not per-tool memory files, which fragment across accounts; keep per-operator preferences in your harness's own memory

**Architecture in one line:** issues live in a local Dolt DB; sync uses `refs/dolt/data` on your git remote; `.beads/issues.jsonl` is a passive export. See https://github.com/gastownhall/beads/blob/main/docs/core-concepts/sync-concepts.md for details and anti-patterns.

## Agent Context Profiles

The managed Beads block is task-tracking guidance, not permission to override repository, user, or orchestrator instructions.

- **Conservative (default)**: Use `bd` for task tracking. Do not run git commits, git pushes, or Dolt remote sync unless explicitly asked. At handoff, report changed files, validation, and suggested next commands.
- **Minimal**: Keep tool instruction files as pointers to `bd prime`; use the same conservative git policy unless active instructions say otherwise.
- **Team-maintainer**: Only when the repository explicitly opts in, agents may close beads, run quality gates, commit, and push as part of session close. A current "do not commit" or "do not push" instruction still wins.

## Session Completion

This protocol applies when ending a Beads implementation workflow. It is subordinate to explicit user, repository, and orchestrator instructions.

1. **File issues for remaining work** - Create beads for anything that needs follow-up
2. **Run quality gates** (if code changed) - Tests, linters, builds
3. **Update issue status** - Close finished work, update in-progress items
4. **Handle git/sync by active profile**:
   ```bash
   # Conservative/minimal/default: report status and proposed commands; wait for approval.
   git status

   # Team-maintainer opt-in only, unless current instructions forbid it:
   git pull --rebase
   git push
   git status
   ```
5. **Hand off** - Summarize changes, validation, issue status, and any blocked sync/commit/push step

**Critical rules:**
- Explicit user or orchestrator instructions override this Beads block.
- Do not commit or push without clear authority from the active profile or the current user request.
- If a required sync or push is blocked, stop and report the exact command and error.
<!-- END BEADS INTEGRATION -->
