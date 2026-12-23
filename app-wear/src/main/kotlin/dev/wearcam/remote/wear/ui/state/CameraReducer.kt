package dev.wearcam.remote.wear.ui.state

import dev.wearcam.remote.protocol.CameraMode
import dev.wearcam.remote.protocol.ControlMessage

// Yang dilaporkan HP.

internal fun Viewfinder.result(action: WatchAction.ShotResult): Viewfinder {
    val pending = shot as? ShotFeedback.Pending
    return when {
        pending?.id != action.id -> this
        action.failure != null -> copy(shot = ShotFeedback.Failed(action.id, action.failure))
        else -> confirmed(pending.request, action.id)
    }
}

private fun Viewfinder.confirmed(
    request: CameraRequest,
    id: Int,
): Viewfinder =
    when (request) {
        CameraRequest.Photo -> copy(shot = ShotFeedback.Taken(id))
        is CameraRequest.Record -> copy(shot = null, recordingSeconds = if (request.on) recordingSeconds ?: 0 else null)
        is CameraRequest.Mode -> copy(shot = null, mode = request.mode)
        is CameraRequest.Lens -> copy(shot = null, lens = request.lens)
    }

internal fun Viewfinder.read(camera: ControlMessage.Camera): Viewfinder {
    // Kamera yang tidak di depan tidak membuktikan apa pun: yang terakhir dipertahankan.
    if (!camera.open) return copy(cameraOpen = false, serviceOff = camera.serviceOff, countdown = null)
    val seen = camera.mode.toCapture()
    val labels = camera.lenses.map { "$it×" }
    val selected = camera.lens?.let { "$it×" }
    return copy(
        cameraOpen = true,
        serviceOff = false,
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
