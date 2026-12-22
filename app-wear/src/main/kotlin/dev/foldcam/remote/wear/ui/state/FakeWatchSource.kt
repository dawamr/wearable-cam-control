package dev.foldcam.remote.wear.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

interface WatchSource {
    val state: StateFlow<WatchUiState>

    fun dispatch(action: WatchAction)
}

private const val TICK_MS = 1_000L
private const val FEEDBACK_MS = 1_500L
private const val CONNECT_MS = 1_500L

/** Sumber data palsu untuk tahap UI; diganti sambungan sungguhan tanpa mengubah layar. */
class FakeWatchSource(
    private val scope: CoroutineScope,
    initial: WatchUiState,
) : WatchSource {
    private val current = MutableStateFlow(initial)
    override val state: StateFlow<WatchUiState> = current

    init {
        scope.launch {
            current.map { it.isTiming() }.distinctUntilChanged().collectLatest { timing ->
                while (timing) {
                    delay(TICK_MS)
                    dispatch(WatchAction.Tick)
                }
            }
        }
        scope.launch {
            current.map { (it as? WatchUiState.Ready)?.view?.shot }.distinctUntilChanged().collectLatest { shot ->
                if (shot != null) {
                    delay(FEEDBACK_MS)
                    dispatch(WatchAction.ClearShot)
                }
            }
        }
    }

    override fun dispatch(action: WatchAction) {
        current.update { reduce(it, action) }
        if (action == WatchAction.ConfirmPairing || action == WatchAction.Reconnect) {
            scope.launch {
                delay(CONNECT_MS)
                dispatch(WatchAction.Connected)
            }
        }
    }

    private fun WatchUiState.isTiming() = this is WatchUiState.Ready && (view.countdown != null || view.recordingSeconds != null)
}
