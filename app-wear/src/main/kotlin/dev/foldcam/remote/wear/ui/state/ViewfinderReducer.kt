package dev.foldcam.remote.wear.ui.state

// Yang diminta pengguna di viewfinder.

/** Timer dan mode terkunci selama hitung mundur dan merekam; zoom tetap bisa selagi merekam. */
internal fun Viewfinder.setting(action: WatchAction): Viewfinder {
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

private fun Viewfinder.askLens(): Viewfinder = if (!cameraOpen || lenses.size < 2) this else request(CameraRequest.Lens(lenses.after(lens)))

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

internal fun Viewfinder.shutter(): Viewfinder =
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

internal fun Viewfinder.tick(): Viewfinder =
    when {
        countdown != null -> if (countdown > 1) copy(countdown = countdown - 1) else copy(countdown = null).capture()
        recordingSeconds != null -> copy(recordingSeconds = recordingSeconds + 1)
        else -> this
    }
