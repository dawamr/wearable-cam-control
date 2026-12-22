package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind

/** Keadaan sebelum HP melaporkan apa pun. */
val blankViewfinder =
    Viewfinder(
        transport = TransportKind.BLUETOOTH,
        fps = 0,
        phoneBattery = 0,
        mode = CaptureMode.PHOTO,
        modes = listOf(CaptureMode.PHOTO),
        lens = "",
        lenses = emptyList(),
        features = emptySet(),
    )

/** Sambungan baru belum tahu apa-apa: timer, dan rekaman yang belum dibantah HP, dibawa dari sebelumnya. */
private fun resumed(
    reported: Viewfinder?,
    previous: Viewfinder?,
): Viewfinder? {
    if (reported == null || previous == null) return reported ?: previous
    val held = previous.recordingSeconds.takeIf { reported.recordingSeconds == null }
    return reported.copy(
        timer = previous.timer,
        mode = if (held != null) previous.mode else reported.mode,
        recordingSeconds = held ?: reported.recordingSeconds,
    )
}

/** Tawaran pemasangan dan "tidak ada HP terpasang" berlaku di layar sambungan mana pun. */
private fun elsewhere(action: WatchAction): WatchUiState? =
    when (action) {
        is WatchAction.PairingOffered -> WatchUiState.Pairing(action.code)
        WatchAction.NotPaired -> WatchUiState.Unpaired
        else -> null
    }

internal fun reducePairing(
    state: WatchUiState.Pairing,
    action: WatchAction,
): WatchUiState =
    when (action) {
        WatchAction.ConfirmPairing -> state.copy(waiting = true)
        WatchAction.Paired -> WatchUiState.Connecting(TransportKind.BLUETOOTH)
        WatchAction.CancelPairing, WatchAction.LinkLost -> WatchUiState.Unpaired
        else -> state
    }

internal fun reduceConnecting(
    state: WatchUiState.Connecting,
    action: WatchAction,
): WatchUiState =
    elsewhere(action) ?: when (action) {
        is WatchAction.Connected -> WatchUiState.Ready(resumed(action.view, state.resume) ?: defaultViewfinder)
        WatchAction.LinkLost -> WatchUiState.Disconnected(state.resume ?: blankViewfinder, LinkProblem.CONNECT_FAILED)
        is WatchAction.LinkEnded -> WatchUiState.Disconnected(state.resume ?: blankViewfinder, action.problem)
        else -> state
    }

internal fun reduceDisconnected(
    state: WatchUiState.Disconnected,
    action: WatchAction,
): WatchUiState =
    elsewhere(action) ?: when (action) {
        WatchAction.Reconnect -> WatchUiState.Connecting(state.last.transport, state.last)
        is WatchAction.Connected -> WatchUiState.Ready(resumed(action.view, state.last) ?: state.last)
        is WatchAction.LinkEnded -> state.copy(problem = action.problem)
        is WatchAction.Retrying -> state.copy(retrying = action.active)
        else -> state
    }

internal fun reduceUnpaired(action: WatchAction): WatchUiState =
    elsewhere(action) ?: when (action) {
        WatchAction.Reconnect -> WatchUiState.Connecting(TransportKind.BLUETOOTH)
        is WatchAction.Connected -> WatchUiState.Ready(action.view ?: defaultViewfinder)
        else -> WatchUiState.Unpaired
    }

/** Keadaan saat aplikasi ditinggalkan: apa pun layarnya, kembali nanti berarti menyambung. */
internal fun suspended(state: WatchUiState): WatchUiState {
    val last =
        when (state) {
            is WatchUiState.Ready -> state.view.copy(countdown = null, shot = null)
            is WatchUiState.Disconnected -> state.last
            is WatchUiState.Connecting -> return state
            WatchUiState.Unpaired, is WatchUiState.Pairing -> blankViewfinder
        }
    return WatchUiState.Connecting(last.transport, last)
}
