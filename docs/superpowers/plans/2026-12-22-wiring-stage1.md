# Wiring Tahap 1: Preview dan Shutter di Tampilan Baru

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Preview dan shutter asli jalan di tampilan v0.1, tanpa adb selain instal.

**Architecture:** Kode spike ditulis ulang ke `:core:transport`, `:core:media`, `:core:camera`. Jam menyambung lewat Bluetooth, menerima alamat Wi-Fi HP, lalu memakai TCP (video dan kontrol) atau jatuh ke Bluetooth. `SessionManager` di HP satu-satunya sumber status; sumber data asli mengimplementasikan `PhoneSource`/`WatchSource`.

**Tech Stack:** Seperti tahap UI, ditambah Hilt (dengan KSP) bila cocok dengan AGP 9.5.3 / Kotlin 2.5.0.

**Spec:** `docs/superpowers/specs/2026-12-22-wiring-v0.1-design.md`

## Global Constraints

- Build lewat `./scripts/gw`; instal dengan `adb install -r`. minSdk HP 31, jam 30. Lint: `ktlintCheck detekt --max-workers=1 --no-parallel`.
- Frame tidak melewati Compose, Flow, atau ViewModel; antrean terbatas; `TCP_NODELAY`; tanpa alokasi per frame.
- Handshake (versi + token) sebelum perintah apa pun; tiap perintah punya ID dan dijalankan sekali.
- Tidak ada ketukan bila jendela aktif bukan aplikasi kamera yang dikenal.
- Selama preview Wi-Fi, shutter lewat TCP; selama preview Bluetooth, lewat RFCOMM.
- String dipisah `values` / `values-in`. Token dari `local.properties` (`foldcam.spikeToken`), tidak di-commit.
- Tidak ada internet, cloud, atau analytics. Commit lokal per task; tidak ada push.

## Review Focus

- Sesi HP dimulai sesudah jam dibuka, atau jam dibuka tanpa sesi: jam menampilkan sebab dan menyambung saat "Hubungkan lagi", tidak berputar selamanya.
- Izin dicabut di Setelan sesudah onboarding: aplikasi kembali ke langkah itu, tidak pura-pura siap.
- Kamera tidak di depan saat shutter ditekan: gagal dengan sebab, tidak ada ketukan ke aplikasi lain.
- Sambungan putus saat menunggu hasil shutter: hasil "tidak membalas", tidak dikirim ulang sebagai foto kedua.
- Dialog rekam layar ditolak atau dibatalkan: panel tetap "Sesi mati" dan tombol bisa ditekan lagi.

---

### Task 1: Buktikan pengecualian baterai di Meizu

**Files:** Modify manifest HP (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), `spike/SpikeActivity.kt` (tombol sementara yang membuka `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).

- [ ] **Step 1:** `adb shell dumpsys deviceidle whitelist -dev.foldcam.remote`, instal, minta pemilik menekan tombol dan mengizinkan, mulai sesi.
- [ ] **Step 2:** Dengan kamera di depan 3 menit, baca `/sys/fs/cgroup/uid_*/pid_*/cgroup.freeze` tiap 10 s. Expected: selalu `0`.
- [ ] **Step 3:** Catat hasil di ledger. Bila beku, langkah BACKGROUND di Task 5 menjadi panduan manual dengan konfirmasi pengguna.
- [ ] **Step 4:** Commit `spike: probe battery exemption on Meizu`.

### Task 2: Protokol v2 dan `:core:transport`

**Files:** Modify `shared/protocol` (+test), `settings.gradle.kts`; Create `core/transport/` dengan `Connection.kt`, `LinkServer.kt`, `Connectors.kt`, `LinkSelector.kt`, `ControlClient.kt` + test.

**Interfaces — Produces:**
```kotlin
const val PROTOCOL_VERSION = 2
ControlMessage.Welcome(host: String?)          // balasan hello di kanal kontrol
ControlMessage.Status(batteryPercent: Int)
Endpoints.CONTROL_TCP_PORT = 47801
class Connection(input, output, closer) : Closeable
class LinkServer(accept, token, serve)          // dipindah apa adanya
data class Link(val transport: TransportKind, val video: Connection, val control: ControlClient)
class LinkSelector(connectors: Connectors) { fun open(): Link }   // RFCOMM kontrol -> Welcome -> TCP, gagal -> RFCOMM
interface Connectors { fun bluetoothControl(): Connection; fun bluetoothVideo(): Connection
  fun tcpVideo(host: String): Connection; fun tcpControl(host: String): Connection }
class ControlClient(connection) { fun send(m); fun readLoop(onMessage: (ControlMessage) -> Unit) }
class CommandLedger { fun runOnce(id: String, run: () -> String?): String? }
```

- [ ] **Step 1: Test:** `helloOfVersionOneIsRejected()`, `welcomeAndStatusRoundTrip()`, `selectorUsesWifiWhenTcpConnects()`, `selectorFallsBackToBluetoothWhenTcpFails()`, `selectorFallsBackWhenHostIsNull()`, `failedSelectionClosesWhatItOpened()`, `aCommandIdRunsOnlyOnce()`; pindahkan test `LinkServer` dan `firstReachable`.
- [ ] **Step 2:** `./scripts/gw :shared:protocol:test :core:transport:testDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implementasi; connector TCP memakai `requestNetwork(TRANSPORT_WIFI)` dan batas sambung 5 s.
- [ ] **Step 4:** Perintah yang sama → PASS.
- [ ] **Step 5:** Commit `feat(transport): protocol v2 and link selection`.

### Task 3: `:core:media`

**Files:** Create `core/media/` berisi `SendQueue`, `SquareCrop`, `FramePacer`, `GlCropper`, `AvcEncoder`, `AvcDecoder`, `FpsMeter`, `Joins.kt` (`stopSender`, `joinThroughInterrupt`), `VideoSender.kt`, `VideoReceiver.kt` + test yang sudah ada.

**Interfaces — Consumes:** `Connection`. **Produces:**
```kotlin
class VideoSender(profile: VideoProfile, screen: VirtualScreen, out: OutputStream, onClosed: () -> Unit) : Closeable
interface VirtualScreen { val width: Int; val height: Int; fun attach(surface: Surface?) }
class VideoReceiver(connection: Connection, profile: VideoProfile, onFps: (Int) -> Unit, onEnd: (Throwable?) -> Unit) : Closeable {
  fun setSurface(surface: Surface?) }
```

- [ ] **Step 1:** Pindahkan test `SendQueue`, `SquareCrop`, `FramePacer`, `FpsMeter`, `StopSender`, `JoinThroughInterrupt`; tambah `receiverReportsEndOnceWhenStreamCloses()` (decoder dipalsukan lewat interface).
- [ ] **Step 2:** `./scripts/gw :core:media:testDebugUnitTest` → FAIL.
- [ ] **Step 3:** Pindahkan kode tanpa log diagnostik per detik.
- [ ] **Step 4:** → PASS. **Step 5:** Commit `feat(media): capture, encode and decode pipeline`.

### Task 4: `:core:camera`

**Files:** Create `core/camera/` berisi `CameraProfile.kt`, `ShutterService.kt`, `KeepAwakeOverlay.kt`, `res/xml`, test; Modify manifest HP.

**Interfaces — Produces:**
```kotlin
data class CameraProfile(packages: Set<String>, touchOnly: Boolean, shutterIds: Set<String>, shutterLabels: Set<String>)
val cameraProfiles: List<CameraProfile>                 // Oppo (klik), Flyme (sentuh)
fun profileFor(packageName: CharSequence?): CameraProfile?
object CameraController { val available: Boolean; suspend fun pressShutter(): String?; fun keepScreenOn(on: Boolean) }
```

- [ ] **Step 1: Test:** `unknownForegroundAppHasNoProfile()`, `flymeIsTouchOnlyOppoClicks()`, `packageListMatchesTheServiceXml()`, pindahkan test pengenalan node.
- [ ] **Step 2:** FAIL. **Step 3:** Implementasi; overlay 1×1 `TYPE_ACCESSIBILITY_OVERLAY` + `FLAG_KEEP_SCREEN_ON`, tidak bisa disentuh.
- [ ] **Step 4:** PASS. **Step 5:** Commit `feat(camera): camera profiles, shutter and keep-awake`.

### Task 5: HP — sesi dan sumber data asli

**Files:** Create `app-phone/.../session/{SessionManager,SessionService,RealPhoneSource,Permissions}.kt` + test; Modify `ui/MainActivity.kt`, `ui/state/*`, `OnboardingScreen`, `SessionScreen`, strings, manifest.

**Interfaces — Consumes:** Task 2–4. **Produces:**
```kotlin
class SessionManager { val state: StateFlow<SessionState>; fun captureStarted(); fun watchAttached(t: TransportKind);
  fun watchDetached(); fun captureStopped() }
sealed interface SessionState { Idle; Waiting; data class Streaming(transport, fps: Int) }
PhoneAction.PermissionsRead(granted: Set<Step>)     // langkah pertama yang belum; semua ada -> SessionPanel
PhoneAction.SessionChanged(session: Session)
PhoneUiState.features: Set<Feature>                 // PAIRING, CALIBRATION; kosong pada sumber asli
```

- [ ] **Step 1: Test:** `illegalTransitionsAreIgnored()`, `watchDetachReturnsToWaiting()`, `permissionsReadPicksFirstMissingStep()`, `revokedPermissionReturnsToItsStep()`, `deniedCaptureLeavesSessionOff()`.
- [ ] **Step 2:** FAIL. **Step 3:** Implementasi. `SCREEN_CAPTURE` hanya penjelasan (selalu dianggap terpenuhi sesudah "Izinkan"); Accessibility, notifikasi, Bluetooth, baterai dibaca dari sistem tiap `onResume`. `SessionService` menjalankan server TCP/RFCOMM, `VideoSender`, `CommandLedger`, mengirim `Welcome` dan `Status` tiap 10 s. Coba Hilt; bila build gagal, rakit manual dan tulis ruling.
- [ ] **Step 4:** PASS + `assembleDebug`. **Step 5:** Commit `feat(phone): real session behind the new UI`.

### Task 6: Jam — sumber data asli

**Files:** Create `app-wear/.../session/RealWatchSource.kt` + test; Modify `PreviewSlot`, `ViewfinderScreen`, `ui/MainActivity.kt`, `WatchUiState` (tambah `features: Set<Feature>` — TIMER, MODE, LENS; kosong pada sumber asli), strings.

**Interfaces — Consumes:** `LinkSelector`, `VideoReceiver`, reducer tahap UI.

- [ ] **Step 1: Test** (link dan receiver palsu): `connectsAndShowsReportedTransport()`, `failedConnectBecomesDisconnected()`, `shutterSendsOneCommandAndShowsItsResult()`, `noReplyWithinThreeSecondsIsAFailure()`, `linkLossWhilePendingDoesNotResend()`, `reconnectOpensANewLink()`.
- [ ] **Step 2:** FAIL. **Step 3:** Implementasi; `PreviewSlot(onSurface)` berisi `SurfaceView` (gambar contoh hanya untuk scene); tombol tanpa fitur disembunyikan; `--es scene` hanya di build debug.
- [ ] **Step 4:** PASS + `assembleDebug`. **Step 5:** Commit `feat(wear): real preview and shutter behind the new UI`.

### Task 7: Hapus spike, uji terima, dokumen

- [ ] **Step 1:** Hapus paket `spike` dan entri manifestnya; `./scripts/gw testDebugUnitTest :shared:protocol:test assembleDebug ktlintCheck detekt --max-workers=1 --no-parallel` → BUILD SUCCESSFUL.
- [ ] **Step 2:** Uji terima di Meizu sesuai "Selesai bila" di spec (instal bersih, 10 foto per jalur, fps 2 menit, tanpa Wi-Fi, sesi 5 menit, latency manual). Tulis `docs/stage1-results.md`.
- [ ] **Step 3:** Perbarui `CLAUDE.md`, commit `docs: stage 1 results`, tutup issue bd.
