package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind

/** Satu-satunya tempat transisi layar jam; aksi yang tidak sah dikembalikan tanpa perubahan. */
fun reduce(
    state: WatchUiState,
    action: WatchAction,
): WatchUiState =
    when (state) {
        is WatchUiState.Ready -> reduceReady(state, action)
        is WatchUiState.Pairing ->
            when (action) {
                WatchAction.ConfirmPairing -> WatchUiState.Connecting(TransportKind.WIFI)
                WatchAction.CancelPairing -> WatchUiState.Unpaired
                else -> state
            }
        is WatchUiState.Connecting ->
            if (action == WatchAction.Connected) WatchUiState.Ready(state.resume ?: defaultViewfinder) else state
        is WatchUiState.Disconnected ->
            when (action) {
                WatchAction.Reconnect -> WatchUiState.Connecting(state.last.transport, state.last)
                WatchAction.Connected -> WatchUiState.Ready(state.last)
                else -> state
            }
        WatchUiState.Unpaired -> state
    }

val defaultViewfinder =
    Viewfinder(
        transport = TransportKind.WIFI,
        fps = 28,
        phoneBattery = 76,
        mode = CaptureMode.PHOTO,
        modes = CaptureMode.entries,
        lens = "1×",
        lenses = listOf("0.6×", "1×", "3×"),
    )

private fun reduceReady(
    state: WatchUiState.Ready,
    action: WatchAction,
): WatchUiState {
    val view = state.view
    return when (action) {
        WatchAction.LinkLost ->
            WatchUiState.Disconnected(view.copy(countdown = null, recordingSeconds = null, shot = null))
        WatchAction.Shutter -> WatchUiState.Ready(view.shutter())
        WatchAction.CancelCountdown -> WatchUiState.Ready(view.copy(countdown = null))
        WatchAction.Tick -> WatchUiState.Ready(view.tick())
        WatchAction.ClearShot -> WatchUiState.Ready(view.copy(shot = null))
        else -> WatchUiState.Ready(view.setting(action))
    }
}

/** Pengaturan terkunci selama hitung mundur dan merekam. */
private fun Viewfinder.setting(action: WatchAction): Viewfinder {
    if (recordingSeconds != null || countdown != null) return this
    return when (action) {
        WatchAction.CycleTimer -> copy(timer = TimerSetting.entries.after(timer))
        WatchAction.NextMode -> copy(mode = modes.after(mode))
        WatchAction.PreviousMode -> copy(mode = modes.asReversed().after(mode))
        WatchAction.NextLens -> copy(lens = lenses.after(lens))
        else -> this
    }
}

private fun <T> List<T>.after(item: T): T = this[(indexOf(item) + 1) % size]

private fun Viewfinder.shutter(): Viewfinder =
    when {
        recordingSeconds != null -> copy(recordingSeconds = null)
        countdown != null -> this
        timer != TimerSetting.OFF -> copy(countdown = timer.seconds, shot = null)
        else -> capture()
    }

private fun Viewfinder.capture(): Viewfinder =
    if (mode == CaptureMode.VIDEO) {
        copy(countdown = null, recordingSeconds = 0)
    } else {
        copy(countdown = null, shot = ShotFeedback.Taken)
    }

private fun Viewfinder.tick(): Viewfinder =
    when {
        countdown != null -> if (countdown <= 1) capture() else copy(countdown = countdown - 1)
        recordingSeconds != null -> copy(recordingSeconds = recordingSeconds + 1)
        else -> this
    }
