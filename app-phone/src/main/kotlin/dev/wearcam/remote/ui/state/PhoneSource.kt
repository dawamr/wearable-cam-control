package dev.wearcam.remote.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

interface PhoneSource {
    val state: StateFlow<PhoneUiState>

    fun dispatch(action: PhoneAction)
}

private const val TICK_MS = 1_000L
private const val FAKE_DELAY_MS = 1_500L

/** Sumber data palsu untuk tahap UI; diganti sambungan sungguhan tanpa mengubah layar. */
class FakePhoneSource(
    private val scope: CoroutineScope,
    initial: PhoneUiState,
) : PhoneSource {
    private val current = MutableStateFlow(initial)
    override val state: StateFlow<PhoneUiState> = current

    init {
        scope.launch {
            current.map { it.screen is PhoneScreen.Pairing }.distinctUntilChanged().collectLatest { pairing ->
                while (pairing) {
                    delay(TICK_MS)
                    dispatch(PhoneAction.Tick)
                }
            }
        }
    }

    override fun dispatch(action: PhoneAction) {
        // Tanpa kamera sungguhan, kalibrasi langsung dianggap selesai.
        val applied =
            when (action) {
                PhoneAction.StartCalibration -> PhoneAction.CalibrationChanged(true)
                PhoneAction.ClearCalibration -> PhoneAction.CalibrationChanged(false)
                else -> action
            }
        val before = current.value
        current.update { reduce(it, applied) }
        val after = current.value
        if (after == before) return
        val screen = after.screen
        val follow =
            when {
                action == PhoneAction.StartSession -> PhoneAction.Connected
                action == PhoneAction.Pair -> PhoneAction.PairedChanged(SAMPLE_WATCH)
                screen is PhoneScreen.Pairing && screen.watchName == null && action != PhoneAction.Tick ->
                    PhoneAction.WatchFound(SAMPLE_WATCH, SAMPLE_CODE)
                else -> return
            }
        scope.launch {
            delay(FAKE_DELAY_MS)
            dispatch(follow)
        }
    }
}
