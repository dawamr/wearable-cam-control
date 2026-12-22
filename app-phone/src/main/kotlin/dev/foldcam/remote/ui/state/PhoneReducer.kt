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
): PhoneUiState {
    val screen =
        when (val screen = state.screen) {
            is PhoneScreen.Onboarding -> onboarding(screen, action)
            is PhoneScreen.Pairing -> pairing(screen, action, state.foldable)
            is PhoneScreen.SessionPanel -> panel(screen, action, state.foldable)
            is PhoneScreen.Calibrate -> calibrate(screen, action, state.foldable)
        }
    return state.copy(screen = screen)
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
    foldable: Boolean,
): PhoneScreen =
    when (action) {
        PhoneAction.Tick -> screen.copy(secondsLeft = (screen.secondsLeft - 1).coerceAtLeast(0))
        PhoneAction.WatchFound -> screen.copy(watchName = SAMPLE_WATCH)
        PhoneAction.SearchAgain -> PhoneScreen.Pairing(screen.code, CODE_SECONDS, null)
        PhoneAction.Pair ->
            if (screen.secondsLeft > 0 && screen.watchName != null) {
                PhoneScreen.SessionPanel(demoSession(SessionPhase.IDLE, foldable))
            } else {
                screen
            }
        else -> screen
    }

private fun panel(
    screen: PhoneScreen.SessionPanel,
    action: PhoneAction,
    foldable: Boolean,
): PhoneScreen {
    val phase = screen.session.phase
    return when {
        action == PhoneAction.StartSession && phase == SessionPhase.IDLE ->
            PhoneScreen.SessionPanel(demoSession(SessionPhase.CONNECTING, foldable))
        action == PhoneAction.Connected && (phase == SessionPhase.CONNECTING || phase == SessionPhase.RECONNECTING) ->
            PhoneScreen.SessionPanel(demoSession(SessionPhase.STREAMING, foldable))
        action == PhoneAction.EndSession && phase != SessionPhase.IDLE ->
            PhoneScreen.SessionPanel(demoSession(SessionPhase.IDLE, foldable))
        action == PhoneAction.OpenCalibration ->
            PhoneScreen.Calibrate(Calibration(defaultMarkers, screen.session.posture), screen.session)
        else -> screen
    }
}

private fun calibrate(
    screen: PhoneScreen.Calibrate,
    action: PhoneAction,
    foldable: Boolean,
): PhoneScreen {
    val calibration = screen.calibration
    return when (action) {
        is PhoneAction.MoveMarker -> {
            val markers =
                calibration.markers.map {
                    if (it.id == action.id) it.copy(x = action.x.coerceIn(0f, 1f), y = action.y.coerceIn(0f, 1f)) else it
                }
            screen.copy(calibration = calibration.copy(markers = markers))
        }
        is PhoneAction.SelectPosture ->
            if (foldable) screen.copy(calibration = calibration.copy(posture = action.posture)) else screen
        PhoneAction.SaveCalibration, PhoneAction.Back -> PhoneScreen.SessionPanel(screen.session)
        else -> screen
    }
}
