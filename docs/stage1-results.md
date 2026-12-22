# Hasil tahap 1: preview, shutter, izin

2026-12-22, Meizu 20 Infinity (potret) dan Galaxy Watch7 (SM-L300), satu jaringan Wi-Fi.

| Syarat "Selesai bila" | Hasil |
|---|---|
| Instal bersih → foto pertama tanpa adb selain instal | Lulus: lima izin dijalankan dari layar onboarding, foto pertama terambil dari jam |
| 10/10 foto lewat Wi-Fi | Lulus: 10 ketukan, 10 berkas di galeri |
| 10/10 foto lewat Bluetooth | Pemilik melaporkan 10 jepretan; di galeri hanya ditemukan 4 berkas sejak 20:00, jadi belum terbukti 10/10 |
| ≥20 fps Wi-Fi selama 2 menit | Lulus: 26–31 fps (teks status di jam, 12 sampel) |
| ≥10 fps Bluetooth selama 2 menit | Angka fps tidak dicatat |
| Jam tanpa Wi-Fi jatuh ke Bluetooth | Lulus menurut pemilik |
| Sesi 5 menit tanpa disentuh, layar tetap menyala | Lulus: layar menyala >9 menit (batas layar HP 2 menit) |
| Latency dicatat | Belum diukur |

## Temuan

- Kamera Flyme menutup sendiri sekitar 5 menit sesudah sentuhan terakhir dan HP kembali ke home. Jam lalu menampilkan 0 fps (layar diam). Shutter tidak mengetuk apa pun di luar kamera, dan preview pulih saat kamera dibuka lagi.
- Foto Flyme tersimpan di `DCIM/`, bukan `DCIM/Camera/`.
- Find N3 belum diuji pada tahap ini.

## Keputusan selama pengerjaan

Dari ledger rencana (Inggris), lengkap dengan alasan dan risikonya.

- Ruling: work in place on branch setup-m0 — no remote — cost: none
- Ruling: T2 reuse TransportKind from :shared:design (api dependency of :core:transport) — avoids moving imports — cost: transport pulls Compose UI transitively
- Ruling: T2 Connectors return connections that already sent hello; token lives in AndroidConnectors(context, token) — keeps LinkSelector(connectors) signature — cost: none
- Ruling: T2 LinkSelector closes the Bluetooth control channel once TCP video+control connect — BT traffic stalled Wi-Fi preview in M0 — cost: T5 must treat that RFCOMM control close as not a watch detach; T6 reconnect goes through open() again
- Ruling: T2 LinkSelector(connectors, welcomeTimeoutMs = 5000) closes a silent control link — RFCOMM read has no timeout — cost: none
- Ruling: T2 Wi-Fi network wait 10 s (spike 15 s), TCP connect 5 s — spec wants fallback within seconds — cost: a slow watch Wi-Fi wake-up lands on Bluetooth
- Ruling: T2 CommandLedger lives in :core:transport, remembers last 64 ids — cost: none
- Ruling: T2 LinkServer copied; spike keeps its own copy until T7 — spike not to be touched beyond the version bump — cost: temporary duplicate
- Task 1: Ruling: probe ran with battery exemption granted and no session service running (stricter than planned); no re-run of the unexempted baseline — M0 already showed the freeze — cost if wrong: BACKGROUND step in Task 5 does not keep the app alive, caught in Task 7
- Task 3: Ruling: media code copied, spike keeps its copy until T7 — spike must keep working meanwhile — cost: temporary duplicate
- Task 3: Ruling: VideoSender gains resize(width, height) — fold/unfold changes the screen size, spike handled it; T5 calls it — cost: none
- Task 3: Ruling: VideoSender closes the raw stream and buffers internally; T5 passes connection.output unbuffered and closes the Connection in onClosed — closing a BufferedOutputStream flushes and can hang — cost: none
- Task 3: Ruling: VideoReceiver.onEnd is not called after close(); onFps ticks every 1 s including 0 during a stall; callbacks come from background threads (T6 must hop to its own scope) — cost: none
- Task 4: Ruling: spike ShutterService removed now, spike capture service calls CameraController — two accessibility services with the same label would confuse the user — cost: accessibility must be re-enabled once on the phone
- Task 4: Ruling: CameraProfile has fallbackX/fallbackY (defaults 0.5/0.9) — PRD asks for a per-profile fallback coordinate — cost: none
- Task 4: Ruling: per-press diagnostic logs (clickable node dump) dropped with the move — cost: calibration stage must add logging again if a new camera is not recognised
- Task 5: Ruling: Hilt 2.61 + KSP 2.3.16 works with kotlin-metadata-jvm 2.5.0 added to ksp/annotationProcessor — no manual fallback needed — cost: drop that dependency once Hilt ships Kotlin 2.5 support
- Task 5: Ruling: Connection gained onAuthenticated (before the trailing closer) so TCP servers can clear the hello read timeout — control/video links idle longer than 5 s — cost: none
- Task 5: Ruling: SessionManager gained previewRate(fps) and VideoSender takeSentCount(); panel fps = frames sent by the phone, not rendered on watch — cost: number can differ from the watch's
- Task 5: Ruling: video serve thread reads the socket to notice the watch leaving while the screen is static — cost: none
- Task 5: Ruling: phase_connecting string now says waiting for the watch — on the real source that phase means exactly that — cost: copy also changes in debug scenes
- Task 6: Ruling: added WatchAction.Stats (fps, phone battery) and FailReason.PRESS_FAILED with its own string — reducer had no way to update numbers, and accessibility/click failures are not "no reply" — cost: none
- Task 6: Ruling: reducer ignores timer/mode/lens actions when the feature is absent — swipe and crown would otherwise crash on an empty lens list — cost: none
- Task 6: Ruling: the link stays open while the watch app is in the background; it closes when the app is closed — no pause/resume behaviour is specified until stage 2 — cost: phone keeps encoding while the watch shows another app
