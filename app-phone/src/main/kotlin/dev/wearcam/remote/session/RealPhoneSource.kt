package dev.wearcam.remote.session

import dev.wearcam.remote.transport.PairedWatch
import dev.wearcam.remote.ui.state.Feature
import dev.wearcam.remote.ui.state.PhoneAction
import dev.wearcam.remote.ui.state.PhoneScreen
import dev.wearcam.remote.ui.state.PhoneSource
import dev.wearcam.remote.ui.state.PhoneUiState
import dev.wearcam.remote.ui.state.Session
import dev.wearcam.remote.ui.state.SessionPhase
import dev.wearcam.remote.ui.state.Step
import dev.wearcam.remote.ui.state.reduce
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
    /** [allow] false: pengguna melewati langkah itu. */
    fun answer(
        step: Step,
        allow: Boolean,
    )

    fun startSession()

    fun endSession()

    /** Layar pairing tampil tetapi kanalnya tidak bisa dibuka: minta Bluetooth dinyalakan. */
    fun startPairing()

    /** Buka kamera lalu pasang lapisan kalibrasi di atasnya. */
    fun calibrate()

    /** Buka aplikasi kamera bawaan. */
    fun openCamera()
}

/** Status sesi hanya datang dari [SessionManager], jam dari [WatchRegistry], titik shutter dari [CalibrationStore]. */
class RealPhoneSource(
    private val scope: CoroutineScope,
    session: StateFlow<SessionState>,
    foldable: Boolean,
    private val registry: WatchRegistry,
    private val calibration: CalibrationStore,
    private val openDoor: (events: PairingEvents) -> PairingDoor?,
) : PhoneSource {
    /** Activity yang sedang hidup; dikosongkan saat ia dihancurkan. */
    var effects: PhoneEffects? = null

    private val current =
        MutableStateFlow(
            PhoneUiState(
                PhoneScreen.Onboarding(Step.SCREEN_CAPTURE),
                foldable,
                session.value.toUi(),
                features = setOf(Feature.PAIRING, Feature.CALIBRATION),
                pairedWatch = registry.watch.value?.name,
            ),
        )
    override val state: StateFlow<PhoneUiState> = current

    private var visible = false
    private var door: PairingDoor? = null

    /** Penanda pembukaan yang berlaku, berhasil atau tidak, supaya tidak diminta berulang tiap detik. */
    private var window: Any? = null

    init {
        scope.launch { session.collect { dispatch(PhoneAction.SessionChanged(it.toUi())) } }
        scope.launch { registry.watch.collect { dispatch(PhoneAction.PairedChanged(it?.name)) } }
        scope.launch { calibration.point.collect { dispatch(PhoneAction.CalibrationChanged(it != null)) } }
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
            PhoneAction.GrantStep, PhoneAction.SkipStep, PhoneAction.AllowBackground -> permission(action)
            PhoneAction.StartSession -> effects?.startSession()
            PhoneAction.EndSession -> effects?.endSession()
            PhoneAction.ForgetWatch -> forget()
            PhoneAction.OpenCamera -> effects?.openCamera()
            is PhoneAction.BluetoothChanged -> bluetooth(action)
            PhoneAction.StartCalibration -> effects?.calibrate()
            PhoneAction.ClearCalibration -> calibration.clear()
            PhoneAction.Pair -> pair()
            PhoneAction.SearchAgain -> {
                // Layar tanpa jam menutup kanal lama; apply membuka yang baru.
                closeDoor()
                apply(action)
            }
            is PhoneAction.PermissionsRead, is PhoneAction.SessionChanged, is PhoneAction.PairedChanged,
            is PhoneAction.WatchFound, PhoneAction.WatchLost, PhoneAction.Tick,
            is PhoneAction.CalibrationChanged, PhoneAction.OpenCalibration, PhoneAction.Back,
            PhoneAction.AskForgetWatch, PhoneAction.KeepWatch,
            -> apply(action)
            else -> Unit
        }
    }

    private fun permission(action: PhoneAction) {
        if (action == PhoneAction.AllowBackground) {
            effects?.answer(Step.BACKGROUND, allow = true)
            return
        }
        val step = (current.value.screen as? PhoneScreen.Onboarding)?.step ?: return
        val allow = action == PhoneAction.GrantStep
        if (allow || step.skippable) effects?.answer(step, allow)
    }

    /** Sesi tanpa jam tidak bisa dipakai, dan panel yang memuat "Akhiri sesi" ikut hilang. */
    private fun forget() {
        if (current.value.session.phase != SessionPhase.IDLE) effects?.endSession()
        registry.forget()
    }

    private fun pair() {
        val before = current.value
        apply(PhoneAction.Pair)
        if (current.value != before) (before.screen as? PhoneScreen.Pairing)?.code?.let { door?.confirm(it) }
    }

    /** Hanya berarti di layar pairing: kanalnya mati bersama Bluetooth. */
    private fun bluetooth(action: PhoneAction.BluetoothChanged) {
        val screen = current.value.screen as? PhoneScreen.Pairing ?: return
        if (action.on && !screen.bluetoothOff) return
        closeDoor()
        apply(action)
    }

    private fun apply(action: PhoneAction) {
        current.update { reduce(it, action) }
        syncDoor()
    }

    private fun syncDoor() {
        val screen = current.value.screen as? PhoneScreen.Pairing
        val wanted = visible && screen != null && screen.secondsLeft > 0 && !screen.bluetoothOff
        if (wanted == (window != null)) return
        if (!wanted) {
            val closed = closeDoor()
            // Permintaan yang tadi tampil ikut terputus bersama kanalnya.
            if (closed && screen?.watchName != null) apply(PhoneAction.WatchLost)
            return
        }
        val opening = Any()
        window = opening
        door = openDoor(events(opening))
        if (door == null) {
            effects?.startPairing()
            apply(PhoneAction.BluetoothChanged(on = false))
        }
    }

    /** True bila tadi ada kanal yang terbuka. */
    private fun closeDoor(): Boolean {
        val closing = door
        closing?.close()
        door = null
        window = null
        return closing != null
    }

    /** Kabar dari kanal yang sudah ditutup diabaikan, kecuali pasangan yang sudah jadi. */
    private fun events(mine: Any) =
        object : PairingEvents {
            override fun found(
                watchName: String,
                code: String,
            ) = whileOpen { dispatch(PhoneAction.WatchFound(watchName, code)) }

            override fun lost() = whileOpen { dispatch(PhoneAction.WatchLost) }

            // Jam sudah menyimpan kuncinya, jadi HP juga harus menyimpan.
            override fun paired(watch: PairedWatch) {
                scope.launch { registry.save(watch) }
            }

            private fun whileOpen(block: () -> Unit) {
                scope.launch { if (window === mine) block() }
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
    val paused = streaming?.showing == false
    return Session(phase, streaming?.transport, streaming?.fps, posture = null, watchName = "", paused = paused)
}
