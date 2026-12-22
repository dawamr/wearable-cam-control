package dev.foldcam.remote.ui.state

const val SAMPLE_CODE = "482913"
const val CODE_SECONDS = 120
const val SAMPLE_WATCH = "Galaxy Watch7"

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

/** Satu-satunya tempat transisi layar HP; aksi yang tidak sah dikembalikan tanpa perubahan. */
fun reduce(
    state: PhoneUiState,
    action: PhoneAction,
): PhoneUiState =
    when (action) {
        is PhoneAction.SessionChanged -> state.copy(session = action.session)
        is PhoneAction.PermissionsRead -> state.copy(screen = permissions(state, action.granted))
        is PhoneAction.PairedChanged -> paired(state, action.watchName)
        PhoneAction.ForgetWatch -> paired(state, null)
        else -> byScreen(state, action)
    }

/** Izin pertama yang belum ada menentukan layar, juga bila dicabut sesudah onboarding. */
private fun permissions(
    state: PhoneUiState,
    granted: Set<Step>,
): PhoneScreen {
    val missing = Step.entries.firstOrNull { it !in granted }
    return when {
        missing != null -> PhoneScreen.Onboarding(missing, granted)
        state.screen !is PhoneScreen.Onboarding -> state.screen
        state.pairedWatch == null -> PhoneScreen.Pairing(state.pairingCode, CODE_SECONDS, null)
        else -> PhoneScreen.SessionPanel
    }
}

/** Sesudah onboarding, ada tidaknya jam menentukan layar pairing atau panel sesi. */
private fun paired(
    state: PhoneUiState,
    name: String?,
): PhoneUiState {
    val screen = state.screen
    val next =
        when {
            screen is PhoneScreen.Onboarding -> screen
            name != null && screen is PhoneScreen.Pairing -> PhoneScreen.SessionPanel
            name == null && screen !is PhoneScreen.Pairing -> PhoneScreen.Pairing(state.pairingCode, CODE_SECONDS, null)
            else -> screen
        }
    return state.copy(screen = next, pairedWatch = name)
}

private fun byScreen(
    state: PhoneUiState,
    action: PhoneAction,
): PhoneUiState =
    when (val screen = state.screen) {
        is PhoneScreen.Onboarding -> state.copy(screen = onboarding(screen, action))
        is PhoneScreen.Pairing -> state.copy(screen = pairing(screen, state.pairingCode, action))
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
    nextCode: String,
    action: PhoneAction,
): PhoneScreen =
    when (action) {
        PhoneAction.Tick -> {
            val left = (screen.secondsLeft - 1).coerceAtLeast(0)
            screen.copy(secondsLeft = left, waiting = screen.waiting && left > 0)
        }
        is PhoneAction.WatchFound ->
            if (screen.secondsLeft > 0) screen.copy(watchName = action.name, waiting = false) else screen
        PhoneAction.WatchLost -> screen.copy(watchName = null, waiting = false)
        PhoneAction.SearchAgain -> PhoneScreen.Pairing(nextCode, CODE_SECONDS, null)
        PhoneAction.Pair ->
            if (screen.secondsLeft > 0 && screen.watchName != null) screen.copy(waiting = true) else screen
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
