package dev.foldcam.remote.ui.state

const val SAMPLE_CODE = "482913"
const val CODE_SECONDS = 120
const val SAMPLE_WATCH = "Galaxy Watch7"

/** Satu-satunya tempat transisi layar HP; aksi yang tidak sah dikembalikan tanpa perubahan. */
fun reduce(
    state: PhoneUiState,
    action: PhoneAction,
): PhoneUiState =
    when (action) {
        is PhoneAction.SessionChanged -> state.copy(session = action.session)
        is PhoneAction.PermissionsRead -> permissions(state, action)
        is PhoneAction.PairedChanged -> paired(state, action.watchName)
        PhoneAction.ForgetWatch -> paired(state, null)
        PhoneAction.AskForgetWatch ->
            state.copy(askingForget = state.screen == PhoneScreen.SessionPanel && state.pairedWatch != null)
        PhoneAction.KeepWatch -> state.copy(askingForget = false)
        is PhoneAction.CalibrationChanged -> calibration(state, action.calibrated)
        else -> byScreen(state, action)
    }

/** Izin pertama yang belum ada dan tidak dilewati menentukan layar, juga bila dicabut sesudah onboarding. */
private fun permissions(
    state: PhoneUiState,
    read: PhoneAction.PermissionsRead,
): PhoneUiState {
    val missing = Step.entries.firstOrNull { it !in read.granted && it !in read.skipped }
    val screen =
        when {
            missing != null -> PhoneScreen.Onboarding(missing, read.granted)
            state.screen !is PhoneScreen.Onboarding -> state.screen
            state.pairedWatch == null -> PhoneScreen.Pairing(null, CODE_SECONDS, null)
            else -> PhoneScreen.SessionPanel
        }
    val skipped = Step.BACKGROUND in read.skipped && Step.BACKGROUND !in read.granted
    return state.copy(screen = screen, backgroundSkipped = skipped)
}

private fun calibration(
    state: PhoneUiState,
    calibrated: Boolean,
): PhoneUiState {
    val screen = if (state.screen is PhoneScreen.Calibrate) PhoneScreen.Calibrate(calibrated) else state.screen
    return state.copy(screen = screen, calibrated = calibrated)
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
            name == null && screen !is PhoneScreen.Pairing -> PhoneScreen.Pairing(null, CODE_SECONDS, null)
            else -> screen
        }
    return state.copy(screen = next, pairedWatch = name, askingForget = state.askingForget && name != null)
}

private fun byScreen(
    state: PhoneUiState,
    action: PhoneAction,
): PhoneUiState =
    when (val screen = state.screen) {
        is PhoneScreen.Onboarding -> state.copy(screen = onboarding(screen, action))
        is PhoneScreen.Pairing -> state.copy(screen = pairing(screen, action))
        // Sesi berjalan terus apa pun layar yang sedang terbuka.
        PhoneScreen.SessionPanel ->
            state.session(action).let {
                if (action == PhoneAction.OpenCalibration) it.copy(screen = PhoneScreen.Calibrate(it.calibrated)) else it
            }
        is PhoneScreen.Calibrate ->
            state.session(action).let { if (action == PhoneAction.Back) it.copy(screen = PhoneScreen.SessionPanel) else it }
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

private fun onboarding(
    screen: PhoneScreen.Onboarding,
    action: PhoneAction,
): PhoneScreen {
    val skipping = action == PhoneAction.SkipStep && screen.step.skippable
    if (action != PhoneAction.GrantStep && !skipping) return screen
    val next = Step.entries.getOrNull(screen.step.ordinal + 1)
    return if (next == null) {
        PhoneScreen.Pairing(null, CODE_SECONDS, null)
    } else {
        PhoneScreen.Onboarding(next, screen.granted + screen.step)
    }
}

private fun pairing(
    screen: PhoneScreen.Pairing,
    action: PhoneAction,
): PhoneScreen =
    when (action) {
        is PhoneAction.BluetoothChanged -> screen.bluetooth(action.on)
        PhoneAction.Tick -> screen.tick()
        is PhoneAction.WatchFound ->
            if (screen.secondsLeft > 0) screen.copy(code = action.code, watchName = action.name, waiting = false) else screen
        PhoneAction.WatchLost -> screen.copy(code = null, watchName = null, waiting = false)
        PhoneAction.SearchAgain -> PhoneScreen.Pairing(null, CODE_SECONDS, null)
        PhoneAction.Pair ->
            if (screen.secondsLeft > 0 && screen.watchName != null) screen.copy(waiting = true) else screen
        else -> screen
    }

private fun PhoneScreen.Pairing.bluetooth(on: Boolean): PhoneScreen.Pairing =
    when {
        !on -> PhoneScreen.Pairing(null, CODE_SECONDS, null, bluetoothOff = true)
        bluetoothOff -> PhoneScreen.Pairing(null, CODE_SECONDS, null)
        else -> this
    }

private fun PhoneScreen.Pairing.tick(): PhoneScreen.Pairing {
    // Tanpa Bluetooth tidak ada kanal, jadi waktunya tidak berjalan.
    if (bluetoothOff) return this
    val left = (secondsLeft - 1).coerceAtLeast(0)
    return copy(secondsLeft = left, waiting = waiting && left > 0)
}
