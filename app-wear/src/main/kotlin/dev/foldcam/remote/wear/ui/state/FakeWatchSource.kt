package dev.foldcam.remote.wear.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
private const val REPLY_MS = 150L
private const val OFFER_MS = 3_000L
private const val FAKE_CODE = "482913"

/** Sumber data palsu untuk tahap UI; diganti sambungan sungguhan tanpa mengubah layar. */
class FakeWatchSource(
    private val scope: CoroutineScope,
    initial: WatchUiState,
) : WatchSource {
    private val current = MutableStateFlow(initial)
    override val state: StateFlow<WatchUiState> = current
    private var follow: Job? = null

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
                if (shot is ShotFeedback.Pending) {
                    delay(REPLY_MS)
                    dispatch(WatchAction.ShotResult(shot.id, null))
                } else if (shot != null) {
                    delay(FEEDBACK_MS)
                    dispatch(WatchAction.ClearShot)
                }
            }
        }
    }

    override fun dispatch(action: WatchAction) {
        current.update { reduce(it, action) }
        val (wait, next) =
            when (action) {
                WatchAction.ConfirmPairing -> CONNECT_MS to WatchAction.Paired
                WatchAction.Paired, WatchAction.Reconnect -> CONNECT_MS to WatchAction.Connected()
                WatchAction.CancelPairing -> OFFER_MS to WatchAction.PairingOffered(FAKE_CODE)
                is WatchAction.Connected, is WatchAction.PairingOffered, WatchAction.LinkLost -> {
                    follow?.cancel()
                    return
                }
                else -> return
            }
        follow?.cancel()
        follow =
            scope.launch {
                delay(wait)
                follow = null
                dispatch(next)
            }
    }

    private fun WatchUiState.isTiming() =
        this is WatchUiState.Ready && (view.countdown != null || (view.recordingSeconds != null && view.cameraOpen))
}
