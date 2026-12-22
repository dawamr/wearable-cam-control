package dev.foldcam.remote.session

import dev.foldcam.remote.transport.PairedWatch
import dev.foldcam.remote.ui.state.Feature
import dev.foldcam.remote.ui.state.PhoneAction
import dev.foldcam.remote.ui.state.PhoneScreen
import dev.foldcam.remote.ui.state.PhoneSource
import dev.foldcam.remote.ui.state.PhoneUiState
import dev.foldcam.remote.ui.state.Session
import dev.foldcam.remote.ui.state.SessionPhase
import dev.foldcam.remote.ui.state.Step
import dev.foldcam.remote.ui.state.reduce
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

private const val TICK_MS = 1_000L

/** Hal yang hanya bisa dilakukan Activity. */
interface PhoneEffects {
    fun grant(step: Step)

    fun startSession()

    fun endSession()

    /** Layar pairing tampil tetapi kanalnya tidak bisa dibuka: minta Bluetooth dinyalakan. */
    fun startPairing()
}

/** Status sesi hanya datang dari [SessionManager], jam terpasang hanya dari [WatchRegistry]. */
class RealPhoneSource(
    private val scope: CoroutineScope,
    session: StateFlow<SessionState>,
    foldable: Boolean,
    private val registry: WatchRegistry,
    private val openDoor: (code: String, events: PairingEvents) -> PairingDoor?,
    private val newCode: () -> String = ::pairingCode,
) : PhoneSource {
    /** Activity yang sedang hidup; dikosongkan saat ia dihancurkan. */
    var effects: PhoneEffects? = null

    private val current =
        MutableStateFlow(
            PhoneUiState(
                PhoneScreen.Onboarding(Step.SCREEN_CAPTURE),
                foldable,
                session.value.toUi(),
                features = setOf(Feature.PAIRING),
                pairedWatch = registry.watch.value?.name,
            ),
        )
    override val state: StateFlow<PhoneUiState> = current

    private var visible = false
    private var door: PairingDoor? = null

    /** Kode yang sudah dicoba dibuka, berhasil atau tidak, supaya tidak diminta berulang tiap detik. */
    private var doorCode: String? = null

    init {
        scope.launch { session.collect { dispatch(PhoneAction.SessionChanged(it.toUi())) } }
        scope.launch { registry.watch.collect { dispatch(PhoneAction.PairedChanged(it?.name)) } }
        scope.launch {
            current.map { it.screen is PhoneScreen.Pairing }.distinctUntilChanged().collectLatest { pairing ->
                while (pairing) {
                    delay(TICK_MS)
                    dispatch(PhoneAction.Tick)
                }
            }
        }
        scope.coroutineContext[Job]?.invokeOnCompletion { door?.close() }
    }

    /** Kanal pairing hanya terbuka selama aplikasi terlihat. */
    fun visible(shown: Boolean) {
        visible = shown
        syncDoor()
    }

    override fun dispatch(action: PhoneAction) {
        when (action) {
            PhoneAction.GrantStep ->
                (current.value.screen as? PhoneScreen.Onboarding)?.let { effects?.grant(it.step) }
            PhoneAction.StartSession -> effects?.startSession()
            PhoneAction.EndSession -> effects?.endSession()
            PhoneAction.ForgetWatch -> registry.forget()
            PhoneAction.Pair -> {
                val before = current.value
                apply(action)
                if (current.value != before) door?.confirm()
            }
            PhoneAction.SearchAgain -> {
                doorCode = null
                apply(action)
            }
            is PhoneAction.PermissionsRead, is PhoneAction.SessionChanged, is PhoneAction.PairedChanged,
            is PhoneAction.WatchFound, PhoneAction.WatchLost, PhoneAction.Tick,
            -> apply(action)
            else -> Unit
        }
    }

    private fun apply(action: PhoneAction) {
        current.update { state ->
            val keep = state.screen is PhoneScreen.Pairing && action != PhoneAction.SearchAgain
            reduce(if (keep) state else state.copy(pairingCode = newCode()), action)
        }
        syncDoor()
    }

    private fun syncDoor() {
        val screen = current.value.screen as? PhoneScreen.Pairing
        val wanted = screen?.code?.takeIf { visible && screen.secondsLeft > 0 }
        if (wanted == doorCode) return
        val closing = door
        closing?.close()
        door = null
        doorCode = wanted
        if (wanted != null) {
            door = openDoor(wanted, events(wanted))
            if (door == null) effects?.startPairing()
        }
        // Permintaan yang tadi tampil ikut terputus bersama kanalnya.
        if (closing != null && screen?.watchName != null) apply(PhoneAction.WatchLost)
    }

    /** Kabar dari kanal yang sudah ditutup diabaikan, kecuali pasangan yang sudah jadi. */
    private fun events(code: String) =
        object : PairingEvents {
            override fun found(watchName: String) = whileOpen { dispatch(PhoneAction.WatchFound(watchName)) }

            override fun lost() = whileOpen { dispatch(PhoneAction.WatchLost) }

            // Jam sudah menyimpan kuncinya, jadi HP juga harus menyimpan.
            override fun paired(watch: PairedWatch) {
                scope.launch { registry.save(watch) }
            }

            private fun whileOpen(block: () -> Unit) {
                scope.launch { if (doorCode == code) block() }
            }
        }
}

private fun SessionState.toUi(): Session {
    val streaming = this as? SessionState.Streaming
    val phase =
        when (this) {
            SessionState.Idle -> SessionPhase.IDLE
            SessionState.Waiting -> SessionPhase.CONNECTING
            is SessionState.Streaming -> SessionPhase.STREAMING
        }
    return Session(phase, streaming?.transport, streaming?.fps, latencyMs = null, posture = null, watchName = "")
}
