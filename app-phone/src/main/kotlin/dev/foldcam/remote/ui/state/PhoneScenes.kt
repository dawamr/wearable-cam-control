package dev.foldcam.remote.ui.state

import dev.foldcam.remote.design.TransportKind

private const val SAMPLE_FPS = 28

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

/** Layar yang bisa dibuka langsung di perangkat: `--es scene <nama>`. */
fun phoneScenes(foldable: Boolean): Map<String, PhoneUiState> {
    fun of(screen: PhoneScreen) = PhoneUiState(screen, foldable)

    fun session(phase: SessionPhase) =
        PhoneUiState(PhoneScreen.SessionPanel, foldable, demoSession(phase, foldable), pairedWatch = SAMPLE_WATCH)
    return linkedMapOf(
        "onboarding" to of(PhoneScreen.Onboarding(Step.SCREEN_CAPTURE)),
        "onboarding-background" to of(PhoneScreen.Onboarding(Step.BACKGROUND, Step.entries.toSet() - Step.BACKGROUND)),
        "pairing" to of(PhoneScreen.Pairing(SAMPLE_CODE, CODE_SECONDS, SAMPLE_WATCH)),
        "pairing-expired" to of(PhoneScreen.Pairing(SAMPLE_CODE, 0, null)),
        "pairing-bluetooth-off" to of(PhoneScreen.Pairing(null, CODE_SECONDS, null, bluetoothOff = true)),
        "idle" to session(SessionPhase.IDLE),
        "connecting" to session(SessionPhase.CONNECTING),
        "streaming" to session(SessionPhase.STREAMING),
        "recording" to session(SessionPhase.RECORDING),
        "reconnecting" to session(SessionPhase.RECONNECTING),
        "forget" to session(SessionPhase.STREAMING).copy(askingForget = true),
        "calibration" to of(PhoneScreen.Calibrate(calibrated = false)),
        "calibration-done" to of(PhoneScreen.Calibrate(calibrated = true)),
    )
}
