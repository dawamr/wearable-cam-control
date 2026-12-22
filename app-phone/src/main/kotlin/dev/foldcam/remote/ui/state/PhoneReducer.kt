package dev.foldcam.remote.ui.state

import dev.foldcam.remote.design.TransportKind

const val SAMPLE_CODE = "482913"
const val CODE_SECONDS = 120
const val SAMPLE_WATCH = "Galaxy Watch7"
private const val SAMPLE_FPS = 28

val defaultMarkers =
    listOf(
        Marker("shutter", x = 0.50f, y = 0.88f),
        Marker("photo", x = 0.50f, y = 0.74f),
        Marker("video", x = 0.30f, y = 0.74f),
        Marker("portrait", x = 0.70f, y = 0.74f),
        Marker("0.6×", x = 0.35f, y = 0.62f),
        Marker("1×", x = 0.50f, y = 0.62f),
        Marker("3×", x = 0.65f, y = 0.62f),
    )

fun demoSession(
    phase: SessionPhase,
    foldable: Boolean,
): Session {
    val live = phase == SessionPhase.STREAMING || phase == SessionPhase.RECORDING
    return Session(
        phase = phase,
        transport = TransportKind.WIFI.takeIf { live },
        fps = SAMPLE_FPS.takeIf { live },
        latencyMs = null,
        posture = Posture.FLEX.takeIf { foldable },
        watchName = SAMPLE_WATCH,
    )
}

/** Satu-satunya tempat transisi layar HP; aksi yang tidak sah dikembalikan tanpa perubahan. */
fun reduce(
    state: PhoneUiState,
    action: PhoneAction,
): PhoneUiState =
    when (action) {
        is PhoneAction.SessionChanged -> state.copy(session = action.session)
        is PhoneAction.PermissionsRead -> state.copy(screen = permissions(state.screen, action.granted))
        else -> byScreen(state, action)
    }

/** Izin pertama yang belum ada menentukan layar, juga bila dicabut sesudah onboarding. */
private fun permissions(
    screen: PhoneScreen,
    granted: Set<Step>,
): PhoneScreen {
    val missing = Step.entries.firstOrNull { it !in granted }
    return when {
        missing != null -> PhoneScreen.Onboarding(missing, granted)
        screen is PhoneScreen.Onboarding -> PhoneScreen.SessionPanel
        else -> screen
    }
}

private fun byScreen(
    state: PhoneUiState,
    action: PhoneAction,
): PhoneUiState =
    when (val screen = state.screen) {
        is PhoneScreen.Onboarding -> state.copy(screen = onboarding(screen, action))
        is PhoneScreen.Pairing -> state.copy(screen = pairing(screen, action))
        // Sesi berjalan terus apa pun layar yang sedang terbuka.
        PhoneScreen.SessionPanel -> panel(state.session(action), action)
        is PhoneScreen.Calibrate -> calibrate(state.session(action), screen, action)
    }

private fun PhoneUiState.session(action: PhoneAction): PhoneUiState {
    val phase = session.phase
    val next =
        when {
            action == PhoneAction.StartSession && phase == SessionPhase.IDLE -> SessionPhase.CONNECTING
            action == PhoneAction.Connected && (phase == SessionPhase.CONNECTING || phase == SessionPhase.RECONNECTING) ->
                SessionPhase.STREAMING
            action == PhoneAction.EndSession && phase != SessionPhase.IDLE -> SessionPhase.IDLE
            else -> return this
        }
    return copy(session = demoSession(next, foldable))
}

private fun PhoneUiState.markersFor(posture: Posture?) = savedMarkers[posture] ?: defaultMarkers

private fun panel(
    state: PhoneUiState,
    action: PhoneAction,
): PhoneUiState {
    if (action != PhoneAction.OpenCalibration) return state
    val posture = state.session.posture
    return state.copy(screen = PhoneScreen.Calibrate(Calibration(state.markersFor(posture), posture)))
}

private fun onboarding(
    screen: PhoneScreen.Onboarding,
    action: PhoneAction,
): PhoneScreen {
    if (action != PhoneAction.GrantStep) return screen
    val next = Step.entries.getOrNull(screen.step.ordinal + 1)
    return if (next == null) {
        PhoneScreen.Pairing(SAMPLE_CODE, CODE_SECONDS, null)
    } else {
        PhoneScreen.Onboarding(next, screen.granted + screen.step)
    }
}

private fun pairing(
    screen: PhoneScreen.Pairing,
    action: PhoneAction,
): PhoneScreen =
    when (action) {
        PhoneAction.Tick -> screen.copy(secondsLeft = (screen.secondsLeft - 1).coerceAtLeast(0))
        PhoneAction.WatchFound -> screen.copy(watchName = SAMPLE_WATCH)
        PhoneAction.SearchAgain -> PhoneScreen.Pairing(screen.code, CODE_SECONDS, null)
        PhoneAction.Pair ->
            if (screen.secondsLeft > 0 && screen.watchName != null) PhoneScreen.SessionPanel else screen
        else -> screen
    }

private fun calibrate(
    state: PhoneUiState,
    screen: PhoneScreen.Calibrate,
    action: PhoneAction,
): PhoneUiState {
    val calibration = screen.calibration

    fun draft(next: Calibration) = state.copy(screen = PhoneScreen.Calibrate(next))
    return when (action) {
        is PhoneAction.MoveMarker -> {
            val markers =
                calibration.markers.map {
                    if (it.id == action.id) it.copy(x = action.x.coerceIn(0f, 1f), y = action.y.coerceIn(0f, 1f)) else it
                }
            draft(calibration.copy(markers = markers))
        }
        is PhoneAction.SelectPosture ->
            if (state.foldable) draft(Calibration(state.markersFor(action.posture), action.posture)) else state
        PhoneAction.SaveCalibration ->
            state.copy(
                screen = PhoneScreen.SessionPanel,
                savedMarkers = state.savedMarkers + (calibration.posture to calibration.markers),
            )
        PhoneAction.Back -> state.copy(screen = PhoneScreen.SessionPanel)
        else -> state
    }
}
