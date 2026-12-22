# Wiring Stages 3 and 4: Timer, Video, Mode, Zoom, Shutter Calibration — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** From the watch the owner takes timed photos, records video, switches Photo/Video/Portrait and picks zoom, and the watch always shows what the phone's camera is really doing.

**Architecture:** The phone reads the camera app's accessibility tree into one `Camera` message and pushes it on change; the watch only displays it. Watch taps become id-carrying commands that the phone presses once and confirms by reading the tree again. Calibration is a touch-capturing overlay over the camera app that stores one shutter point.

**Tech Stack:** Kotlin, coroutines, kotlinx.serialization, AccessibilityService, DataStore Preferences, Compose / Compose for Wear OS, Hilt (phone), JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-22-wiring-stage3-4-design.md` (Indonesian, approved). Meizu UI dumps: `docs/superpowers/specs/flyme-dumps/`.

## Global Constraints

- Build with `./scripts/gw`. Full checks: `testDebugUnitTest :shared:protocol:test assembleDebug ktlintCheck detekt lintDebug --max-workers=1 --no-parallel`. minSdk phone 31, watch 30, `:core:camera` 30.
- App strings in `values` (English) and `values-in` (Indonesian). No internet, cloud or analytics. Local commits only, no push.
- Protocol version 4; both apps are updated together.
- Timer is Off or 3 s only, run by the watch.
- Every command carries an id, runs once, and is never resent after a lost link.
- Phone waits at most 2.5 s for a command to show in the camera; the watch waits 4 s for the reply.
- The phone reads the camera every 500 ms while a watch is connected, and sends `Camera` on connect and on change.
- Nothing is read or pressed unless the active window belongs to a known camera package; for any other window only the package name is looked at.
- FoldCam never stops a recording by itself (not on link loss, not on End session).
- Flyme presses are touches (`touchOnly`), never `ACTION_CLICK`.
- Oppo profile stays shutter-only: reported as Photo, no mode list, no lens list.
- `uiautomator dump` unbinds FoldCam's accessibility service while it runs: never use it during an acceptance run.
- adb: Homebrew `adb`, Meizu at `192.168.100.157:41543`, never `adb kill-server`. No screenshots of the camera view.

## Review Focus

- The camera leaves the front while the phone is confirming **stop recording**: the command fails; a missing recording clock must not read as "stopped". (Task 5)
- The camera closes, the mode changes or the link drops during the 3 s countdown: nothing is sent. (Task 8)
- A reply arrives after the watch already gave up: the screen does not flip back to success. (Task 8)
- The camera shows zoom chips with empty text (its settings strip is open): no blank lens on the watch. (Task 3)
- A recording runs past an hour, or the clock text is unreadable: the watch shows the right seconds, or 0, and still REC. (Task 3)

---

### Task 1: When do the Meizu zoom chips appear? (investigation)

**Files:** Create `docs/stage34-results.md`.

On the first read after opening the camera only `bx_zoom_second` existed; `bx_zoom_first`/`third` appeared after a mode change. The design asks for the cause before code depends on the lens list. Needs the Meizu awake and unlocked; if it is not available, record that here, continue, and do this inside Task 11.

- [ ] **Step 1:** `adb -s 192.168.100.157:41543 shell am force-stop com.flyme.bxcamera`, open with `am start -a android.media.action.STILL_IMAGE_CAMERA -p com.flyme.bxcamera`, then `uiautomator dump` at about 2 s and 15 s. Note which `bx_zoom_*` ids exist.
- [ ] **Step 2:** Repeat the dump after each of: a tap on the preview; a switch to Video and back; leaving to home and reopening.
- [ ] **Step 3:** Write a short "Zoom chips" section: what made the chips appear, per step. The design stays as it is (the watch shows only the lenses present). If the result suggests FoldCam should do something to reveal them, write it as a suggestion for the owner; do not build it.
- [ ] **Step 4:** Commit `docs: when the Flyme zoom chips appear`.

### Task 2: Protocol v4 (`:shared:protocol`)

**Files:** Modify `ControlMessage.kt`, `FrameCodec.kt` (`PROTOCOL_VERSION = 4`), `ControlMessageTest.kt`, `AuthTest.kt`; rename uses in `core/transport/src/test/.../ControlClientTest.kt`, `ControlServer.kt`, `ControlServerTest.kt`, `RealWatchSource.kt`, `RealWatchSourceTest.kt`.

**Interfaces — Produces:**

```kotlin
enum class CameraMode { PHOTO, VIDEO, PORTRAIT, OTHER }

// inside ControlMessage, @SerialName in the comment
sealed interface Command : ControlMessage { val id: String }
data class Shutter(override val id: String) : Command                          // "shutter"
data class Record(override val id: String, val on: Boolean) : Command          // "record"
data class SetMode(override val id: String, val mode: CameraMode) : Command    // "set_mode"
data class SetLens(override val id: String, val lens: String) : Command        // "set_lens"
data class CommandOk(val id: String)                                           // "ok", replaces ShotOk
data class CommandFailed(val id: String, val reason: String)                   // "failed", replaces ShotFailed
data class Camera(                                                             // "camera"
    val open: Boolean,
    val mode: CameraMode = CameraMode.PHOTO,
    val modes: List<CameraMode> = emptyList(),
    val lenses: List<String> = emptyList(),   // "0.5", "1", "2": no "x"
    val lens: String? = null,
    val recordingSeconds: Int? = null,
)

// top level
object FailureReason {
    const val CAMERA_NOT_FOREGROUND = "camera_not_foreground"
    const val TIMEOUT = "timeout"
    const val WRONG_MODE = "wrong_mode"
    const val NOT_CONFIRMED = "not_confirmed"
    const val NOT_FOUND = "not_found"
    const val CALIBRATING = "calibrating"
}
```

- [ ] **Step 1: Test:** in `ControlMessageTest` add `Record("a", true)`, `SetMode("b", CameraMode.PORTRAIT)`, `SetLens("c", "0.5")`, `CommandOk("a")`, `CommandFailed("a", FailureReason.WRONG_MODE)`, `Camera(open = false)` and a `Camera` with every field set to the round-trip list; add `protocolVersionIsFour()`.
- [ ] **Step 2:** `./scripts/gw :shared:protocol:test` → FAIL (unresolved references).
- [ ] **Step 3:** Implement and rename the old reply types everywhere listed; no behaviour change in the apps.
- [ ] **Step 4:** `./scripts/gw testDebugUnitTest :shared:protocol:test` → PASS.
- [ ] **Step 5:** Commit `feat(protocol): v4 camera state and commands`.

### Task 3: Reading the camera screen (`:core:camera`)

**Files:** Create `core/camera/src/main/kotlin/.../CameraReader.kt`, `CameraReaderTest.kt`; Modify `CameraProfile.kt`, `core/camera/build.gradle.kts` (add `api(project(":shared:protocol"))`).

**Interfaces — Consumes:** Task 2. **Produces:**

```kotlin
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)   // width, height, centerX, centerY
data class ScreenNode(val id: String?, val text: String?, val bounds: Bounds)     // id without "package:id/"; visible nodes only
data class CameraControls(
    val modeRoots: Map<String, CameraMode>,
    val modeTitleId: String,
    val modeLabels: Map<CameraMode, Set<String>>,   // lower case
    val lensIds: List<String>,
    val recordingIds: Set<String>,
    val recordingTimeId: String,
)
// CameraProfile gains: val controls: CameraControls? = null
fun readCamera(profile: CameraProfile?, nodes: List<ScreenNode>): ControlMessage.Camera
fun nextModeTitle(controls: CameraControls, nodes: List<ScreenNode>, current: CameraMode, target: CameraMode): ScreenNode?
fun lensChip(controls: CameraControls, nodes: List<ScreenNode>, lens: String): ScreenNode?
```

Flyme values (Oppo keeps `controls = null`): roots `camera_photo_root`→PHOTO, `camera_video_root`→VIDEO, `camera_portrait_root`→PORTRAIT, `camera_time_lapse_root`→OTHER; titles `bx_module_title` with PHOTO `photo`/`foto`, VIDEO `video`, PORTRAIT `portrait`/`potret`; lenses `bx_zoom_first`, `bx_zoom_second`, `bx_zoom_third`; recording `riv_video_pause`, `riv_video_snap`; clock `recording_time`.

Rules:
- `profile == null` → `Camera(open = false)`; `controls == null` → `Camera(open = true)`.
- No known root → `OTHER`. `modes` is always PHOTO, VIDEO, PORTRAIT when controls exist (the title strip disappears while recording).
- A chip's lens is its text without a trailing `x`; the one with `x` is selected; empty text is skipped.
- Recording = mode VIDEO and any `recordingIds` node present; seconds from `HH:MM:SS`, 0 if unreadable.
- `nextModeTitle`: the target's title if at least 96 px wide; else the first such title among PHOTO, VIDEO, PORTRAIT that is not `current`; else null.

- [ ] **Step 1: Test.** A helper `dump(name)` parses `../../docs/superpowers/specs/flyme-dumps/<name>.xml` with `javax.xml.parsers` into `ScreenNode`s.

| Test | Input | Expected |
|---|---|---|
| `photoShowsThreeLensesWithOneSelected` | `photo` | `Camera(true, PHOTO, [PHOTO, VIDEO, PORTRAIT], ["0.5","1","2"], "1", null)` |
| `aLoneChipIsTheOnlyLens` | `photo-one-chip` | lenses `["1"]`, lens `"1"` |
| `draggedZoomIsReported` | `photo-zoom-dragged` | lenses `["1.6"]`, lens `"1.6"` |
| `portraitHasNoUltraWide` | `portrait` | PORTRAIT, `["1","2"]` |
| `idleVideoIsNotRecording` | `video` | VIDEO, `recordingSeconds == null` |
| `recordingReportsTheCameraClock` | `recording` | VIDEO, 6, three modes |
| `unknownRootIsOther` | synthetic nodes | OTHER |
| `chipsWithEmptyTextAreDropped` | chips `""`, `"1x"`, `""` | lenses `["1"]` |
| `recordingClockOverAnHourOrUnreadable` | `01:02:03`, then `--` | 3723, then 0 |
| `aProfileWithoutControlsIsPlainPhoto` | Oppo profile | `Camera(open = true)` |
| `noProfileIsClosed` | null | `Camera(open = false)` |
| `modeTitleOnScreenIsPressedDirectly` | `photo`, PHOTO→VIDEO | node with text `VIDEO` |
| `anOffScreenTitleIsReachedThroughAVisibleOne` | PORTRAIT title 9 px wide, current OTHER | the PHOTO node |
| `noVisibleTitleGivesNull` | no titles | null |
| `lensChipIsFoundByItsNumber` | `photo`, `"0.5"` | centre (529, 2100) |

- [ ] **Step 2:** `./scripts/gw :core:camera:testDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement as pure functions, no Android types.
- [ ] **Step 4:** → PASS.
- [ ] **Step 5:** Commit `feat(camera): read mode, zoom and recording from the camera screen`.

### Task 4: Pressing mode and zoom, calibrated shutter point (`:core:camera`)

**Files:** Create `ShutterPoint.kt`, `ShutterPointTest.kt`; Modify `CameraController.kt`, `ShutterService.kt`, `CameraProfileTest.kt`.

**Interfaces — Consumes:** Task 3. **Produces:**

```kotlin
data class ShutterPoint(val x: Float, val y: Float, val windowWidth: Int, val windowHeight: Int) {
    /** Screen coordinates, or null when the camera window has another size. */
    fun on(window: Bounds): Pair<Float, Float>?
}
// CameraController
@Volatile var shutterPoint: ShutterPoint?
suspend fun read(): ControlMessage.Camera          // open = false when the service is off or does not answer in 1 s
suspend fun pressShutter(): String?                // order: shutterPoint, node, profile fallback
suspend fun pressMode(target: CameraMode): String? // one press toward target; NOT_FOUND when there is no title
suspend fun pressLens(lens: String): String?       // NOT_FOUND when there is no chip
```

- `read` and the presses run on the main thread and re-check `profileFor(rootInActiveWindow.packageName)` before touching the tree.
- Only window-state events are subscribed, so the node cache goes stale: before each walk call `clearCache()` (API 33+), otherwise `refresh()` each node. Without this the recording clock and zoom text never change.
- A press is a touch at the node's centre for `touchOnly` profiles, else `ACTION_CLICK` on the nearest clickable ancestor.

- [ ] **Step 1: Test:** `pointOnTheSameWindowSizeGivesScreenCoordinates` (`ShutterPoint(0.5f, 0.9f, 1000, 2000)` on `Bounds(0, 100, 1000, 2100)` → `(500f, 1900f)`), `pointFromAnotherScreenSizeIsIgnored` (on `Bounds(0, 0, 2000, 2000)` → null), `readingWithoutTheServiceSaysClosed`, `pressingModeOrLensWithoutTheServiceSaysSo` (`"accessibility_off"`).
- [ ] **Step 2:** `./scripts/gw :core:camera:testDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement; keep the existing 3 s press timeout for all presses.
- [ ] **Step 4:** → PASS. The gestures and tree walk are verified on the Meizu in Task 11.
- [ ] **Step 5:** Commit `feat(camera): press mode and zoom, honour a calibrated shutter point`.

### Task 5: Running and confirming commands (`:app-phone`)

**Files:** Create `session/CameraCommands.kt`, `session/AccessibilityCameraPort.kt`, `test/.../session/CameraCommandsTest.kt`.

**Interfaces — Consumes:** Tasks 2 and 4. **Produces:**

```kotlin
interface CameraPort {
    fun read(): ControlMessage.Camera
    fun shutter(): String?
    fun tapMode(target: CameraMode): String?
    fun tapLens(lens: String): String?
    val calibrating: Boolean
}
class CameraCommands(camera: CameraPort, confirmMs: Long = 2_500, pollMs: Long = 100, sleep: (Long) -> Unit = Thread::sleep) {
    fun run(command: ControlMessage.Command): String?   // null = done, else a FailureReason
}
class AccessibilityCameraPort : CameraPort             // runBlocking over CameraController; calibrating = false until Task 10
```

First, for every command: `calibrating` → `CALIBRATING`; camera not open → `CAMERA_NOT_FOREGROUND`. Then:

| Command | Does | Done when |
|---|---|---|
| `Shutter` | mode VIDEO or OTHER → `WRONG_MODE`; else shutter | the press returns null |
| `Record(on)` | mode not VIDEO → `WRONG_MODE`; already `on` → done; else shutter | camera **open** and `(recordingSeconds != null) == on` |
| `SetMode(m)` | recording → `WRONG_MODE`; already `m` → done; else `tapMode(m)`, wait for the mode to change, repeat, at most 3 presses | mode `== m` |
| `SetLens(l)` | already `l` → done; else `tapLens(l)` | lens `== l` |

A press failure is returned as it is. The `confirmMs` budget is shared by all steps of one command; running out gives `NOT_CONFIRMED`. If the camera leaves during the wait, the reason is `CAMERA_NOT_FOREGROUND`.

- [ ] **Step 1: Test** with a fake port (scripted `read()` results, recorded presses, `sleep = {}`): `photoPressesTheShutterInPhotoAndPortrait`, `photoIsRefusedInVideoAndOtherModes`, `recordOnPressesAndWaitsForTheClock`, `recordOnWhileRecordingPressesNothing`, `recordOffWhileIdlePressesNothing`, `cameraLeavingWhileConfirmingStopIsAFailure`, `anUnconfirmedRecordIsReportedAfterTheBudget` (25 polls), `modeStepsThroughAVisibleTitle`, `modeGivesUpAfterThreePresses`, `modeIsLockedWhileRecording`, `selectedLensPressesNothing`, `lensWaitsForTheChipToBeSelected`, `nothingIsPressedWhileCalibrating`, `aClosedCameraIsRefused`.
- [ ] **Step 2:** `./scripts/gw :app-phone:testDebugUnitTest --tests '*CameraCommandsTest'` → FAIL. **Step 3:** Implement. **Step 4:** → PASS.
- [ ] **Step 5:** Commit `feat(phone): run camera commands and confirm them`.

### Task 6: Control server pushes camera state (`:app-phone`)

**Files:** Modify `session/ControlServer.kt`, `session/SessionService.kt`, `test/.../session/ControlServerTest.kt`.

**Interfaces — Consumes:** Task 5. **Produces:**

```kotlin
data class Heartbeat(intervalMs: Long = 1_500, deadMs: Long = 4_500, cameraMs: Long = 500)
class ControlServer(host, battery, ledger, camera: () -> ControlMessage.Camera, heartbeat, onDead, run: (ControlMessage.Command) -> String?)
```

On each connection: `Welcome`, `Status`, `Camera`, then `Camera` again whenever a poll every `cameraMs` differs from the last one sent on that connection; polling stops when the connection ends. Commands go through `ledger.runOnce(id) { run(command) }` and answer `CommandOk` / `CommandFailed`.

- [ ] **Step 1: Test:** `welcomeStatusAndCameraComeBeforeAnyReply` (replaces the existing welcome test), `aRepeatedCommandIdRunsOnce` (two `Record("a", true)` → one run, two `CommandOk`), `aFailureCarriesItsReason`, `cameraIsSentAgainOnlyWhenItChanges` (fake camera changes once → exactly two `Camera` messages), `cameraIsNotReadAfterTheWatchLeaves`; keep `aSlowShutterIsNotSilence` on the new `run`.
- [ ] **Step 2:** `./scripts/gw :app-phone:testDebugUnitTest --tests '*ControlServerTest'` → FAIL. **Step 3:** Implement and wire `AccessibilityCameraPort` + `CameraCommands` into `SessionService.begin`.
- [ ] **Step 4:** `./scripts/gw :app-phone:testDebugUnitTest` → PASS. **Step 5:** Commit `feat(phone): push camera state and accept commands`.

### Task 7: Watch state follows the phone (`:app-wear`)

**Files:** Modify `ui/state/WatchUiState.kt`, `WatchReducer.kt`, `LinkReducer.kt`, `FakeWatchSource.kt`, `WatchScenes.kt`, `WatchReducerTest.kt`, `FakeWatchSourceTest.kt`; `ui/screens/ViewfinderScreen.kt` and both `strings.xml` (only the new enum branches: `mode_other` "Other"/"Lain", `fail_not_changed` "Camera didn't change"/"Kamera tidak berubah").

**Interfaces — Consumes:** Task 2. **Produces:**

```kotlin
enum class CaptureMode { PHOTO, VIDEO, PORTRAIT, OTHER }
enum class TimerSetting(val seconds: Int) { OFF(0), S3(3) }
enum class FailReason { CAMERA_NOT_FOREGROUND, NO_REPLY, PRESS_FAILED, NOT_CHANGED }
sealed interface CameraRequest {
    data object Photo : CameraRequest
    data class Record(val on: Boolean) : CameraRequest
    data class Mode(val mode: CaptureMode) : CameraRequest
    data class Lens(val lens: String) : CameraRequest   // label, "0.5×"
}
ShotFeedback.Pending(val id: Int, val request: CameraRequest = CameraRequest.Photo)
Viewfinder.cameraOpen: Boolean = true
val Viewfinder.shownMode: CaptureMode   // the requested mode while a Mode request is pending
val Viewfinder.shownLens: String        // likewise
WatchAction.CameraRead(val camera: ControlMessage.Camera)
```

Rules:
- Shutter, mode and lens produce a `Pending` request and change nothing else; one request at a time. Video mode: `Record(on = recordingSeconds == null)`. With timer on, Shutter starts the countdown first, except to stop a recording.
- A successful `ShotResult`: `Photo` → `Taken`; the others apply their change (never resetting a clock already running) and clear `shot`.
- Ignored: shutter when `!cameraOpen` or mode `OTHER`; mode and lens when `!cameraOpen`; timer and mode while recording or counting down; lens while counting down or with fewer than two lenses. Lens stays usable while recording.
- From `OTHER`, both next and previous mode request PHOTO.
- `CameraRead`: `open = false` sets `cameraOpen = false` and keeps mode, lenses and recording clock. Otherwise mode, modes, lenses (`"$it×"`), lens and clock come from the message; `features` = TIMER, plus MODE/LENS when their lists are not empty. A countdown is cancelled when the camera closes or the mode differs.
- Link loss and leaving the app keep `recordingSeconds`; `Connected` keeps the previous timer, and the previous clock until the phone says otherwise.
- `defaultViewfinder` lenses become `0.5×, 1×, 2×`. New scenes: `camera-closed`, `other-mode`, `disconnected-recording`.

- [ ] **Step 1: Test.** New in `WatchReducerTest`: `timerTogglesOffAndThreeSeconds`, `videoShutterAsksToStartThenStop`, `theRecordingClockComesFromThePhone`, `stoppingNeedsNoCountdown`, `timerAndModeAreLockedWhileRecordingButLensIsNot`, `aModeRequestShowsItsTargetUntilItFails`, `otherModeHasNoShutterAndReturnsToPhoto`, `closedCameraKeepsTheClockAndRefusesTheShutter`, `aChangedCameraCancelsTheCountdown` (closed, and mode changed), `linkLossAndReconnectKeepRecordingAndTimer`. Update the existing tests these rules change.
- [ ] **Step 2:** `./scripts/gw :app-wear:testDebugUnitTest` → FAIL. **Step 3:** Implement; the fake source answers every `Pending` with success and keeps ticking its own clock.
- [ ] **Step 4:** → PASS. **Step 5:** Commit `feat(wear): state for video, mode, zoom and a three second timer`.

### Task 8: Watch sends commands and counts down (`:app-wear`)

**Files:** Modify `session/RealWatchSource.kt`, `session/ShotSender.kt`, `RealWatchSourceTest.kt`.

**Interfaces — Consumes:** Tasks 2 and 7. **Produces:**

```kotlin
suspend fun ShotSender.send(link: WatchLink, shot: Int, command: (id: String) -> ControlMessage.Command, sendFailed: () -> Unit)
```

- `Photo`→`Shutter`, `Record`→`Record`, `Mode`→`SetMode`, `Lens`→`SetLens` (label without `×`). Reply wait 4 000 ms.
- Failure mapping: `camera_not_foreground`→`CAMERA_NOT_FOREGROUND`; `timeout`→`NO_REPLY`; `wrong_mode`, `not_confirmed`, `not_found`→`NOT_CHANGED`; anything else→`PRESS_FAILED`.
- `Camera` messages become `WatchAction.CameraRead`.
- While a countdown runs, dispatch `Tick` every 1 s on the source's scope. Recording time is never ticked locally.

- [ ] **Step 1: Test:** `aCameraMessageShowsModeLensAndRecording`, `videoShutterSendsRecordOnThenOff`, `modeAndLensSendTheirCommands`, `theCountdownSendsOneCommandAtZero`, `aCancelledOrInterruptedCountdownSendsNothing` (cancel; link lost; `Camera(open = false)`), `noReplyWithinFourSecondsIsAFailure` (replaces the 3 s test), `aLateReplyAfterTheTimeoutIsIgnored`, `reconnectKeepsTheTimerAndShowsThePhonesRecording`.
- [ ] **Step 2:** `./scripts/gw :app-wear:testDebugUnitTest --tests '*RealWatchSourceTest'` → FAIL. **Step 3:** Implement. **Step 4:** → PASS.
- [ ] **Step 5:** Commit `feat(wear): send camera commands and run the countdown`.

### Task 9: Watch screens (`:app-wear`)

**Files:** Modify `ui/screens/ViewfinderScreen.kt`, `Controls.kt`, `LinkScreens.kt`, `ui/MainActivity.kt`, both `strings.xml`.

**Interfaces — Consumes:** Task 7. `ShutterButton` gains `enabled: Boolean`; `ViewfinderScreen` gains `focusFeedback: Boolean`; `DisconnectedScreen` gains `recording: Boolean`.

- Shutter: red in Video (`shownMode`), stop square while recording, disabled (same dimming as side buttons) when the camera is closed or mode is Other.
- Mode button shows `shownMode`; disabled while recording or closed. Lens chip shows `shownLens`; enabled when the camera is open and there are at least two lenses, also while recording.
- Camera closed: amber pill with the existing `fail_camera` string over the preview; the REC pill stays if a clock is held.
- Disconnected with a held clock: extra line `phone_still_recording` "Phone keeps recording" / "HP terus merekam".
- Haptic `CONFIRM` when recording starts and when it stops, not on first composition.
- Focus bracket only when `focusFeedback`; `MainActivity` passes `live == null`.

- [ ] **Step 1:** Implement.
- [ ] **Step 2:** `./scripts/gw :app-wear:testDebugUnitTest assembleDebug lintDebug` → success.
- [ ] **Step 3:** Install the watch APK and open each of `ready`, `countdown`, `recording`, `camera-closed`, `other-mode`, `disconnected-recording` with `--es scene <name>`; screenshot each (fake data, no camera view) and check nothing is clipped on the round screen. No watch connected: say so in the report instead of skipping silently.
- [ ] **Step 4:** Commit `feat(wear): video, mode, zoom and camera-closed screens`.

### Task 10: Shutter calibration

**Files:** Create `core/camera/.../CalibrationOverlay.kt`, `app-phone/.../session/CalibrationStore.kt`; Modify `core/camera` `ShutterPoint.kt`, `ShutterPointTest.kt`, `CameraController.kt`, `ShutterService.kt`, `res/values{,-in}/strings.xml`; `app-phone` `FoldCamApp.kt`, `ui/MainActivity.kt`, `ui/state/PhoneUiState.kt`, `PhoneReducer.kt`, `PhoneScenes.kt`, `ui/screens/CalibrationScreen.kt` (rewrite), `session/RealPhoneSource.kt`, `AccessibilityCameraPort.kt`, both `strings.xml`, and the phone tests.

**Interfaces — Produces:**

```kotlin
fun shutterPointAt(rawX: Float, rawY: Float, window: Bounds): ShutterPoint?        // null outside the window
fun CameraController.calibrate(onDone: (ShutterPoint?) -> Unit)
val CameraController.calibrating: Boolean                                          // true only while the overlay is attached
interface CalibrationStore { val point: StateFlow<ShutterPoint?>; fun save(point: ShutterPoint); fun clear() }
data class PhoneScreen.Calibrate(val calibrated: Boolean)
PhoneAction.OpenCalibration, StartCalibration, ClearCalibration, CalibrationChanged(calibrated: Boolean), Back
fun PhoneEffects.calibrate()
```

- `CalibrationStore` is DataStore-backed like `DataStoreWatchRegistry` (corrupt file → not calibrated, read blocking at construction). Every change also sets `CameraController.shutterPoint`, and `FoldCamApp.onCreate` creates the store so the point is there before any press.
- `calibrate()` in the activity starts `MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA`, then calls `CameraController.calibrate`; the callback saves through the store, not the activity.
- Overlay: wait up to 10 s for a known camera in front, remember its window bounds, then add a full-screen `TYPE_ACCESSIBILITY_OVERLAY` (`FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`) with "Tap the shutter button" / "Ketuk tombol shutter" and Cancel. The tap is consumed, then a marker shows there with Save and Retry. Remove the overlay, calling `onDone(null)`, when another app comes to the front; a root from FoldCam's own package is not "another app" (touching the overlay can make it the active window).
- Calibrate screen: status (Automatic / Calibrated), **Calibrate**, **Clear calibration** (only when calibrated), Back, and one line saying it is only needed when the watch's shutter does not work.
- Remove `Marker`, `Calibration`, `defaultMarkers`, `savedMarkers`, `MoveMarker`, `SelectPosture`, `SaveCalibration`, the marker strings and their tests. `Posture` stays.
- `RealPhoneSource` takes the store, enables `Feature.CALIBRATION`, and handles `OpenCalibration`, `Back`, `StartCalibration`, `ClearCalibration` (today `else -> Unit` would swallow them).

- [ ] **Step 1: Test:** `ShutterPointTest.aTapInsideTheCameraWindowIsNormalised` and `aTapOutsideIsIgnored`; `PhoneReducerTest.openingCalibrationShowsItsStatus`, `calibrationChangesUpdateTheScreen`, `backReturnsToTheSameSession`; `RealPhoneSourceTest.startingCalibrationAsksTheActivity`, `aSavedPointShowsAsCalibrated`, `clearingEmptiesTheStore`.
- [ ] **Step 2:** `./scripts/gw testDebugUnitTest` → FAIL. **Step 3:** Implement. **Step 4:** `./scripts/gw testDebugUnitTest assembleDebug lintDebug` → PASS.
- [ ] **Step 5:** Commit `feat: calibrate the shutter by tapping it over the camera`.

### Task 11: Device acceptance and docs

**Files:** Modify `docs/stage34-results.md`, `CLAUDE.md` (and `AGENTS.md` where it mirrors it).

- [ ] **Step 1:** Run the full checks from Global Constraints → all green; record the test count.
- [ ] **Step 2:** Install both APKs with `adb -s <serial> install -r`. Re-enable the accessibility service if the install switched it off. Ask the owner (`ghostex needs-you add`) before the runs that need hands on the phone or create many files.
- [ ] **Step 3:** On the Meizu and SM-L300, record pass/fail and numbers for each:
  - 3 s timer: one photo after the countdown; a cancelled countdown takes none.
  - 10 record start/stop cycles from the watch → 10 video files; watch clock within 1 s of the phone.
  - Recording started and stopped on the phone shows on the watch within 2 s.
  - Photo/Video/Portrait 10 switches from the watch without a failure; a switch on the phone shows within 2 s.
  - Zoom 0.5/1/2 from the watch; Portrait offers only what it has.
  - Watch Bluetooth and Wi-Fi off while recording: the phone keeps recording; after reconnect the watch shows REC and can stop it.
  - 6 minutes of recording untouched: note whether the camera closes itself (a limit to report, not to fix here).
  - Camera closed: the watch says so within 2 s.
  - Calibrate, take a photo with it, clear, take another.
  - 10 shutter taps → 10 photos.
  - Preview stays ≥20 fps (Wi-Fi) and ≥10 fps (Bluetooth) with the camera being read.
- [ ] **Step 4:** Update `CLAUDE.md` "Current state" and the protocol paragraph (v4, camera state, what Oppo lacks); `bd close foldcam-37q` if the camera-closed check passed; file beads for anything left.
- [ ] **Step 5:** Commit `docs: stage 3 and 4 results`.
