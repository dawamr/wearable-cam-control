package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage

/** Satu-satunya tempat transisi layar jam; aksi yang tidak sah dikembalikan tanpa perubahan. */
fun reduce(
    state: WatchUiState,
    action: WatchAction,
): WatchUiState =
    if (action == WatchAction.Suspended) {
        suspended(state)
    } else {
        when (state) {
            is WatchUiState.Ready -> reduceReady(state, action)
            is WatchUiState.Pairing -> reducePairing(state, action)
            is WatchUiState.Connecting -> reduceConnecting(state, action)
            is WatchUiState.Disconnected -> reduceDisconnected(state, action)
            WatchUiState.Unpaired -> reduceUnpaired(action)
        }
    }

val defaultViewfinder =
    Viewfinder(
        transport = TransportKind.WIFI,
        fps = 28,
        phoneBattery = 76,
        mode = CaptureMode.PHOTO,
        modes = listOf(CaptureMode.PHOTO, CaptureMode.VIDEO, CaptureMode.PORTRAIT),
        lens = "1×",
        lenses = listOf("0.5×", "1×", "2×"),
    )

private fun reduceReady(
    state: WatchUiState.Ready,
    action: WatchAction,
): WatchUiState {
    val view = state.view
    return when (action) {
        WatchAction.LinkLost -> view.ended(LinkProblem.LINK_LOST)
        is WatchAction.LinkEnded -> view.ended(action.problem)
        WatchAction.Shutter -> WatchUiState.Ready(view.shutter())
        WatchAction.CancelCountdown -> WatchUiState.Ready(view.copy(countdown = null))
        WatchAction.Tick -> WatchUiState.Ready(view.tick())
        WatchAction.ClearShot -> WatchUiState.Ready(if (view.shot is ShotFeedback.Pending) view else view.copy(shot = null))
        is WatchAction.ShotResult -> WatchUiState.Ready(view.result(action))
        is WatchAction.CameraRead -> WatchUiState.Ready(view.read(action.camera))
        is WatchAction.Stats ->
            WatchUiState.Ready(
                view.copy(
                    fps = action.fps ?: view.fps,
                    phoneBattery = action.phoneBattery ?: view.phoneBattery,
                    transport = action.transport ?: view.transport,
                ),
            )
        else -> WatchUiState.Ready(view.setting(action))
    }
}

private fun Viewfinder.ended(problem: LinkProblem) =
    // HP terus merekam, jadi durasi terakhir dipertahankan.
    WatchUiState.Disconnected(
        copy(countdown = null, shot = null),
        problem,
        // Hanya foto yang hasilnya tidak bisa dilihat lagi; mode, zoom, dan rekaman dilaporkan HP sendiri.
        shotUnconfirmed = (shot as? ShotFeedback.Pending)?.request == CameraRequest.Photo,
    )

/** Timer dan mode terkunci selama hitung mundur dan merekam; zoom tetap bisa selagi merekam. */
private fun Viewfinder.setting(action: WatchAction): Viewfinder {
    if (countdown != null || (recordingSeconds != null && action != WatchAction.NextLens)) return this
    return when (action) {
        WatchAction.CycleTimer -> ifHas(Feature.TIMER) { copy(timer = TimerSetting.entries.after(timer)) }
        WatchAction.NextMode -> ifHas(Feature.MODE) { askMode(modes) }
        WatchAction.PreviousMode -> ifHas(Feature.MODE) { askMode(modes.asReversed()) }
        WatchAction.NextLens -> ifHas(Feature.LENS) { askLens() }
        else -> this
    }
}

private fun Viewfinder.askMode(order: List<CaptureMode>): Viewfinder {
    if (!cameraOpen) return this
    // Dari mode yang tidak dikenal FoldCam, satu-satunya jalan adalah kembali ke Foto.
    val target = if (mode == CaptureMode.OTHER) CaptureMode.PHOTO else order.after(mode)
    return request(CameraRequest.Mode(target))
}

private fun Viewfinder.askLens(): Viewfinder =
    if (!cameraOpen || lenses.size < 2) this else request(CameraRequest.Lens(lenses.after(lens)))

/** Satu permintaan sekaligus; layar baru berubah sesudah HP membuktikannya. */
private fun Viewfinder.request(request: CameraRequest): Viewfinder =
    if (shot is ShotFeedback.Pending) {
        this
    } else {
        copy(countdown = null, shot = ShotFeedback.Pending(shotCount + 1, request), shotCount = shotCount + 1)
    }

private fun Viewfinder.ifHas(
    feature: Feature,
    change: () -> Viewfinder,
) = if (feature in features) change() else this

private fun <T> List<T>.after(item: T): T = this[(indexOf(item) + 1) % size]

private fun Viewfinder.shutter(): Viewfinder =
    when {
        !cameraOpen || mode == CaptureMode.OTHER || countdown != null || shot is ShotFeedback.Pending -> this
        timer != TimerSetting.OFF && recordingSeconds == null -> copy(countdown = timer.seconds, shot = null)
        else -> capture()
    }

private fun Viewfinder.capture(): Viewfinder =
    request(
        when {
            recordingSeconds != null -> CameraRequest.Record(on = false)
            mode == CaptureMode.VIDEO -> CameraRequest.Record(on = true)
            else -> CameraRequest.Photo
        },
    )

private fun Viewfinder.result(action: WatchAction.ShotResult): Viewfinder {
    val pending = shot as? ShotFeedback.Pending
    if (pending?.id != action.id) return this
    if (action.failure != null) return copy(shot = ShotFeedback.Failed(action.id, action.failure))
    return when (val request = pending.request) {
        CameraRequest.Photo -> copy(shot = ShotFeedback.Taken(action.id))
        is CameraRequest.Record -> copy(shot = null, recordingSeconds = if (request.on) recordingSeconds ?: 0 else null)
        is CameraRequest.Mode -> copy(shot = null, mode = request.mode)
        is CameraRequest.Lens -> copy(shot = null, lens = request.lens)
    }
}

private fun Viewfinder.read(camera: ControlMessage.Camera): Viewfinder {
    // Kamera yang tidak di depan tidak membuktikan apa pun: yang terakhir dipertahankan.
    if (!camera.open) return copy(cameraOpen = false, countdown = null)
    val seen = camera.mode.toCapture()
    val labels = camera.lenses.map { "$it×" }
    val selected = camera.lens?.let { "$it×" }
    return copy(
        cameraOpen = true,
        mode = seen,
        modes = camera.modes.map { it.toCapture() },
        lenses = labels,
        lens = selected.orEmpty(),
        recordingSeconds = camera.recordingSeconds,
        // Rekaman yang mulai di HP juga membatalkan: di angka nol shutter akan berarti stop.
        countdown = countdown.takeIf { seen == mode && camera.recordingSeconds == null },
        features =
            setOfNotNull(
                Feature.TIMER,
                Feature.MODE.takeIf { camera.modes.isNotEmpty() },
                Feature.LENS.takeIf { labels.isNotEmpty() && selected != null },
            ),
    )
}

private fun CameraMode.toCapture() =
    when (this) {
        CameraMode.PHOTO -> CaptureMode.PHOTO
        CameraMode.VIDEO -> CaptureMode.VIDEO
        CameraMode.PORTRAIT -> CaptureMode.PORTRAIT
        CameraMode.OTHER -> CaptureMode.OTHER
    }

private fun Viewfinder.tick(): Viewfinder =
    when {
        countdown != null -> if (countdown > 1) copy(countdown = countdown - 1) else copy(countdown = null).capture()
        recordingSeconds != null -> copy(recordingSeconds = recordingSeconds + 1)
        else -> this
    }
