package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind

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
        is WatchAction.Stats -> WatchUiState.Ready(view.stats(action))
        else -> WatchUiState.Ready(view.setting(action))
    }
}

private fun Viewfinder.stats(action: WatchAction.Stats) =
    copy(
        fps = action.fps ?: fps,
        phoneBattery = action.phoneBattery ?: phoneBattery,
        transport = action.transport ?: transport,
    )

private fun Viewfinder.ended(problem: LinkProblem) =
    // HP terus merekam, jadi durasi terakhir dipertahankan.
    WatchUiState.Disconnected(
        copy(countdown = null, shot = null),
        problem,
        // Hanya foto yang hasilnya tidak bisa dilihat lagi; mode, zoom, dan rekaman dilaporkan HP sendiri.
        shotUnconfirmed = (shot as? ShotFeedback.Pending)?.request == CameraRequest.Photo,
        recordingUnconfirmed = (shot as? ShotFeedback.Pending)?.request is CameraRequest.Record,
    )
