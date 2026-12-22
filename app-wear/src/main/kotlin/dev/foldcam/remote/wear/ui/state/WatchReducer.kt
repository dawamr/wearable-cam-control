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
        is WatchUiState.Connecting -> connecting(state, action)
        is WatchUiState.Disconnected ->
            when (action) {
                WatchAction.Reconnect -> WatchUiState.Connecting(state.last.transport, state.last)
                is WatchAction.Connected -> WatchUiState.Ready(action.view ?: state.last)
                else -> state
            }
        WatchUiState.Unpaired ->
            if (action is WatchAction.PairingOffered) WatchUiState.Pairing(action.code) else state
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

private fun connecting(
    state: WatchUiState.Connecting,
    action: WatchAction,
): WatchUiState =
    when (action) {
        is WatchAction.Connected -> WatchUiState.Ready(action.view ?: state.resume ?: defaultViewfinder)
        WatchAction.LinkLost ->
            state.resume?.let { WatchUiState.Disconnected(it, LinkProblem.CONNECT_FAILED) } ?: WatchUiState.Unpaired
        else -> state
    }

private fun reduceReady(
    state: WatchUiState.Ready,
    action: WatchAction,
): WatchUiState {
    val view = state.view
    return when (action) {
        WatchAction.LinkLost ->
            WatchUiState.Disconnected(
                view.copy(countdown = null, recordingSeconds = null, shot = null),
                shotUnconfirmed = view.shot is ShotFeedback.Pending,
            )
        WatchAction.Shutter -> WatchUiState.Ready(view.shutter())
        WatchAction.CancelCountdown -> WatchUiState.Ready(view.copy(countdown = null))
        WatchAction.Tick -> WatchUiState.Ready(view.tick())
        WatchAction.ClearShot -> WatchUiState.Ready(if (view.shot is ShotFeedback.Pending) view else view.copy(shot = null))
        is WatchAction.ShotResult -> WatchUiState.Ready(view.result(action))
        is WatchAction.Stats ->
            WatchUiState.Ready(
                view.copy(fps = action.fps ?: view.fps, phoneBattery = action.phoneBattery ?: view.phoneBattery),
            )
        else -> WatchUiState.Ready(view.setting(action))
    }
}

/** Pengaturan terkunci selama hitung mundur dan merekam. */
private fun Viewfinder.setting(action: WatchAction): Viewfinder {
    if (recordingSeconds != null || countdown != null) return this
    return when (action) {
        WatchAction.CycleTimer -> ifHas(Feature.TIMER) { copy(timer = TimerSetting.entries.after(timer)) }
        WatchAction.NextMode -> ifHas(Feature.MODE) { copy(mode = modes.after(mode)) }
        WatchAction.PreviousMode -> ifHas(Feature.MODE) { copy(mode = modes.asReversed().after(mode)) }
        WatchAction.NextLens -> ifHas(Feature.LENS) { copy(lens = lenses.after(lens)) }
        else -> this
    }
}

private fun Viewfinder.ifHas(
    feature: Feature,
    change: () -> Viewfinder,
) = if (feature in features) change() else this

private fun <T> List<T>.after(item: T): T = this[(indexOf(item) + 1) % size]

private fun Viewfinder.shutter(): Viewfinder =
    when {
        recordingSeconds != null -> copy(recordingSeconds = null)
        countdown != null || shot is ShotFeedback.Pending -> this
        timer != TimerSetting.OFF -> copy(countdown = timer.seconds, shot = null)
        else -> capture()
    }

private fun Viewfinder.capture(): Viewfinder =
    if (mode == CaptureMode.VIDEO) {
        copy(countdown = null, recordingSeconds = 0)
    } else {
        copy(countdown = null, shot = ShotFeedback.Pending(shotCount + 1), shotCount = shotCount + 1)
    }

private fun Viewfinder.result(action: WatchAction.ShotResult): Viewfinder {
    if (shot != ShotFeedback.Pending(action.id)) return this
    val done = action.failure?.let { ShotFeedback.Failed(action.id, it) } ?: ShotFeedback.Taken(action.id)
    return copy(shot = done)
}

private fun Viewfinder.tick(): Viewfinder =
    when {
        countdown != null -> if (countdown <= 1) capture() else copy(countdown = countdown - 1)
        recordingSeconds != null -> copy(recordingSeconds = recordingSeconds + 1)
        else -> this
    }
