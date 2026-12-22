# Wiring Stage 2: Pairing, Reconnect, Transport Switching — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The watch is paired once with up to two phones, reconnects by itself and moves between Wi-Fi and Bluetooth without being touched; the fixed token is gone.

**Architecture:** Protocol v3 adds a mutual HMAC handshake per connection and signed control lines, both as pure code in `:shared:protocol`. `:core:transport` runs the handshake, pairing and phone selection behind interfaces that tests fake. `RealWatchSource` owns heartbeat, retry and upgrade timing under virtual time.

**Tech Stack:** Kotlin, coroutines, kotlinx.serialization, DataStore Preferences, `javax.crypto` HmacSHA256, Hilt (phone), JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-22-wiring-stage2-design.md`

## Global Constraints

- Build with `./scripts/gw`; checks: `testDebugUnitTest :shared:protocol:test assembleDebug ktlintCheck detekt lintDebug --max-workers=1 --no-parallel`. minSdk phone 31, watch 30.
- Strings in `values` and `values-in`. No internet, cloud or analytics. Local commits only.
- Key: 256-bit random, made by the phone, stored in DataStore, never sent again after pairing. Never logged.
- Pairing code: 6 digits, valid 120 s. One watch per phone; one key per phone on the watch.
- Heartbeat every 1.5 s, dead after 4.5 s. Retry delays 1, 2, 4, then 5 s; stop after 2 minutes. Wi-Fi probe every 30 s while on Bluetooth.
- No Bluetooth traffic while the preview is on Wi-Fi.
- A pending shot is never resent.
- The watch keeps its screen on only while the preview shows; no ambient mode.
- **Before Task 1:** the stage 1 Bluetooth acceptance (bd `foldcam-qvp`) is run and recorded.

## Review Focus

- Pairing abandoned after only one side confirmed (app closed, code expired): neither side stores a key, and pairing again works.
- Phone presses **Lupakan jam** while the watch is connected: the watch ends at "needs pairing", not in a retry loop.
- Both phones run a session: the watch takes the last used one every time.
- **Hubungkan lagi** tapped repeatedly while an attempt is still blocking: only one link is opened.
- Watch app left and reopened after the phone restarted its session: connects without pairing again.

---

### Task 1: Handshake and signed lines (`:shared:protocol`)

**Files:** Create `shared/protocol/.../Auth.kt`, `AuthTest.kt`; Modify `ControlMessage.kt`, `FrameCodec.kt` (`PROTOCOL_VERSION = 3`), `Endpoints.kt`.

**Interfaces — Produces:**
```kotlin
enum class Channel { CONTROL, VIDEO }
ControlMessage.Hello(protocolVersion: Int, watchId: String = "", channel: Channel = Channel.CONTROL, nonce: String = "")
ControlMessage.Challenge(nonce: String, proof: String)
ControlMessage.Proof(proof: String)
ControlMessage.Rejected(reason: RejectReason)          // UNPAIRED, VERSION
ControlMessage.Bye
ControlMessage.PairRequest(watchId: String, watchName: String)
ControlMessage.PairOffer(code: String, key: String, phoneName: String)
ControlMessage.PairConfirm
ControlMessage.PairDone
ControlMessage.Status(batteryPercent: Int, host: String? = null)
Endpoints.PAIRING_UUID = UUID.fromString("6f1d0f3e-8a52-4c47-9c1b-2f0e7a51c003")
object Auth { fun newKey(): ByteArray; fun newNonce(): String
  fun phoneProof(key, channel, watchNonce, phoneNonce): String; fun watchProof(same): String; fun sessionKey(same): ByteArray }
class LineSigner(sessionKey: ByteArray, sending: Side) { fun sign(message): String; fun verify(line): ControlMessage }  // enum Side { PHONE, WATCH }
```
Signed line: `<seq> <base64 mac> <json>`, mac = HMAC-SHA256(sessionKey, "<sender>|<seq>|<json>") truncated to 16 bytes. `verify` throws `IOException` on a bad mac or a sequence not higher than the last one.

- [ ] **Step 1: Test:** `proofsDifferBySideChannelAndNonce()`, `signedLineRoundTrips()`, `tamperedLineIsRejected()`, `replayedLineIsRejected()`, `ownLineReflectedBackIsRejected()`, `unsignedLineIsRejected()`, `versionTwoHelloStillDecodes()` (`{"type":"hello","protocolVersion":2,"token":"x"}` → `Hello` with `protocolVersion == 2`; set `ignoreUnknownKeys`).
- [ ] **Step 2:** `./scripts/gw :shared:protocol:test` → FAIL. **Step 3:** Implement; remove `isValidHello`. Nonce 16 random bytes, key 32, `SecureRandom`, `java.util.Base64`.
- [ ] **Step 4:** → PASS. **Step 5:** Commit `feat(protocol): v3 handshake and signed control lines`.

### Task 2: Authenticated connections (`:core:transport`)

**Files:** Create `Handshake.kt`, `HandshakeTest.kt`; Modify `LinkServer.kt`, `ControlClient.kt`, `Connectors.kt`, `LinkSelector.kt`, their tests.

**Interfaces — Consumes:** Task 1. **Produces:**
```kotlin
class UnpairedException : IOException
class VersionException : IOException
object Handshake {
  fun client(connection, watchId: String, channel: Channel, key: ByteArray): ByteArray            // returns session key
  fun server(connection, keyFor: (watchId: String) -> ByteArray?): Accepted?                      // null = rejected and told why
  data class Accepted(watchId: String, channel: Channel, sessionKey: ByteArray) }
class LinkServer(accept, keyFor: (String) -> ByteArray?, channel: Channel, serve: (Connection, ByteArray) -> Unit)
class ControlClient(connection, signer: LineSigner)     // send/readLoop use signed lines; readLoop throws on a bad line
data class PhoneId(address: String, name: String, watchId: String, key: ByteArray)
interface Connectors { fun bluetoothControl(phone: PhoneId): Secured; fun bluetoothVideo(phone): Secured
  fun tcpVideo(phone, host: String): Secured; fun tcpControl(phone, host): Secured }              // data class Secured(connection, sessionKey)
```
A connection on the wrong `channel` for its server is rejected.

- [ ] **Step 1: Test** (piped streams): `bothSidesAgreeOnASessionKey()`, `wrongKeyIsRejected()`, `unknownWatchGetsUnpaired()`, `oldVersionGetsVersion()`, `replayedProofIsRejected()`, `impostorPhoneIsRejectedByTheWatch()`, `wrongChannelIsRejected()`; adapt `LinkServerTest`, `LinkSelectorTest`, `ControlClientTest`.
- [ ] **Step 2:** `./scripts/gw :core:transport:testDebugUnitTest` → FAIL. **Step 3:** Implement. The hello read timeout stays 5 s and covers the whole handshake.
- [ ] **Step 4:** → PASS. **Step 5:** Commit `feat(transport): mutual handshake and signed control`.

(The apps do not compile until Tasks 4 and 5; run module tests only in Tasks 2 and 3.)

### Task 3: Pairing and phone selection (`:core:transport`)

**Files:** Create `Pairing.kt`, `PhoneSelector.kt`, tests; Modify `Connectors.kt`, `LinkSelector.kt`.

**Interfaces — Produces:**
```kotlin
data class PairedWatch(id: String, name: String, key: ByteArray)
class PairingHost(connection, code: String, phoneName: String, newKey: () -> ByteArray) {
  fun awaitRequest(): String            // watch name
  fun confirm(): PairedWatch }          // after the user pressed Pair; returns only when PairConfirm arrived and PairDone was sent
class PairingClient(connection, watchId: String, watchName: String) {
  fun request(): PairingOffer           // data class PairingOffer(code, phoneName)
  fun confirm(): ByteArray }            // key, only after PairDone
interface PhoneRegistry { fun watchId(): String; fun all(): List<PhoneId>; fun save(phone: PhoneId); fun forget(address: String)
  fun lastAddress(): String?; fun setLast(address: String) }
sealed interface Opened { data class Connected(phone: PhoneId, link: Link, host: String?); data class Offer(address: String, client: PairingClient, offer: PairingOffer)
  data object NotPaired }
class PhoneSelector(connectors, registry, pairingCandidates: () -> List<Pair<String, () -> Connection>>) {
  fun open(lookForPairing: Boolean): Opened          // throws IOException when nothing answers
  fun upgrade(phone: PhoneId, host: String): Link? }
```
`open`: pairing offers first (only when `lookForPairing` or the registry is empty), then paired phones with `lastAddress` first. An `UnpairedException` over Bluetooth forgets that phone and continues; an empty registry afterwards returns `NotPaired`.

- [ ] **Step 1: Test:** `keyIsStoredOnlyAfterBothConfirm()`, `abandonedPairingReturnsNothing()` (stream closes between confirm steps → `IOException` on both sides), `offerComesBeforeAnotherPhonesSession()`, `lastUsedPhoneIsTriedFirst()`, `unpairedPhoneIsForgotten()`, `noPhonesAndNoOfferIsNotPaired()`, `upgradeReturnsWifiLinkOrNull()`.
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS. **Step 5:** Commit `feat(transport): pairing and phone selection`.

### Task 4: Phone — pairing, forget, keys

**Files:** Create `app-phone/.../session/{WatchRegistry,PairingListener}.kt` + tests; Modify `ui/state/*`, `SetupScreens`, `SessionScreen`, `MainActivity`, `RealPhoneSource`, `SessionService`, `PhoneLinks`, `ControlServer`, `ScreenShare`, `build.gradle.kts`, strings.

**Interfaces — Consumes:** Tasks 1–3. **Produces:**
```kotlin
interface WatchRegistry { val watch: StateFlow<PairedWatch?>; fun save(w: PairedWatch); fun forget() }   // DataStore implementation
PhoneAction.PairedChanged(watchName: String?); PhoneAction.WatchFound(name: String); PhoneAction.ForgetWatch
PhoneUiState.pairedWatch: String?
PhoneEffects.startPairing(); confirmPairing(); forgetWatch()
ControlServer(..., heartbeat: Heartbeat(intervalMs = 1_500, deadMs = 4_500), onDead: () -> Unit)
```
Permissions done and no paired watch → `Pairing`; paired → `SessionPanel`, titled with the watch name. Real source `features = {PAIRING}`. `PairingListener` listens on `PAIRING_UUID` only while the pairing screen shows and the code has seconds left. `ControlServer` sends `Ping` every 1.5 s, closes after 4.5 s of silence and then drops the video viewer; `SessionService.onDestroy` sends `Bye` first. `ForgetWatch` also drops the current viewer.

- [ ] **Step 1: Test:** `unpairedPhoneShowsPairingAfterPermissions()`, `forgettingReturnsToPairing()`, `expiredCodeCannotPair()`, `silentWatchIsDropped()`, `controlServerPingsAndAnswersPing()`, `registryRoundTripsTheWatch()`.
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** `:app-phone:testDebugUnitTest :app-phone:assembleDebug` → PASS. **Step 5:** Commit `feat(phone): real pairing and forget watch`.

### Task 5: Watch — pairing and two phones

**Files:** Create `app-wear/.../session/DataStorePhoneRegistry.kt`; Modify `RealWatchSource`, `WatchLink`, `ui/MainActivity`, `ui/state/*`, `LinkScreens`, `build.gradle.kts`, strings; tests.

**Interfaces — Consumes:** Task 3 `PhoneSelector`, `PhoneRegistry`. **Produces:**
```kotlin
sealed interface WatchOpened { data class Link(link: WatchLink, phone: PhoneId); data class Offer(code: String, confirm: () -> Unit, cancel: () -> Unit); data object NotPaired }
RealWatchSource(scope, open: (lookForPairing: Boolean) -> WatchOpened, io, newId)
LinkProblem adds SESSION_ENDED, UPDATE_NEEDED
```
`confirm` blocks and saves the key; afterwards the source opens again. `NotPaired` → `Unpaired`, retried on the normal schedule. `Bye` → `SESSION_ENDED`; `VersionException` → `UPDATE_NEEDED` with no retry.

- [ ] **Step 1: Test:** `offerShowsTheCodeAndConfirmConnects()`, `cancelGoesBackToUnpaired()`, `byeShowsSessionEnded()`, `oldVersionAsksForUpdateAndStops()`, `rejectedPairingEndsAtUnpaired()`.
- [ ] **Step 2:** FAIL. **Step 3:** Implement; unhide the existing pairing screens. **Step 4:** `:app-wear:testDebugUnitTest :app-wear:assembleDebug` → PASS. **Step 5:** Commit `feat(wear): real pairing with two phones`.

### Task 6: Watch — heartbeat, retry, lifecycle

**Files:** Modify `RealWatchSource`, `ui/MainActivity`, `ui/state/*`, `LinkScreens`, strings; tests.

**Interfaces — Produces:** `RealWatchSource.pause()`, `resume()`; `WatchUiState.Disconnected(last, problem, shotUnconfirmed, retrying: Boolean)`.
The source sends `Ping` every 1.5 s and treats 4.5 s without a message as lost (replaces the 25 s watchdog). `onStop` → `pause()` (close, no retries); `onStart` → `resume()`. `Reconnect` tries at once and restarts the 2-minute window. `FLAG_KEEP_SCREEN_ON` only while `Ready`.

- [ ] **Step 1: Test:** `silenceOfFourAndAHalfSecondsIsALostLink()`, `retriesAfter1247Then5Seconds()`, `stopsRetryingAfterTwoMinutes()`, `tappingReconnectWhileOpeningOpensOnce()`, `pauseClosesAndStopsRetrying()`, `resumeConnectsAgain()`, `pendingShotIsNotResentByARetry()`.
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS. **Step 5:** Commit `feat(wear): heartbeat and automatic reconnect`.

### Task 7: Back to Wi-Fi

**Files:** Modify `RealWatchSource`, `WatchLink`, `ControlServer`; tests.

**Interfaces — Consumes:** `PhoneSelector.upgrade`, `Status.host`. **Produces:** `RealWatchSource(..., upgrade: (PhoneId, String) -> WatchLink?)`.
While on Bluetooth with a known host, call `upgrade` every 30 s; on success start the new link before closing the old one, and ignore the old link's events.

- [ ] **Step 1: Test:** `probesWifiEveryThirtySecondsOnBluetooth()`, `successfulProbeSwitchesWithoutDisconnecting()`, `neverProbesOnWifi()`, `failedProbeKeepsBluetooth()`, `statusCarriesTheCurrentHost()`.
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS. **Step 5:** Commit `feat(wear): switch back to wifi`.

### Task 8: Remove the token, accept on devices, document

- [ ] **Step 1:** Remove `LINK_TOKEN`, `foldcam.spikeToken` and the `local.properties` reading from both build files; full checks → BUILD SUCCESSFUL; `grep -rn "LINK_TOKEN\|spikeToken" --exclude-dir=build .` finds nothing outside `docs/`.
- [ ] **Step 2:** Update `README.md` (sensitive permissions, and that the preview on Wi-Fi is not encrypted) and `CLAUDE.md`.
- [ ] **Step 3:** Run the spec's "Selesai bila" on Meizu (and Find N3 if present); write `docs/stage2-results.md`; commit `docs: stage 2 results`; close the bd issue.
