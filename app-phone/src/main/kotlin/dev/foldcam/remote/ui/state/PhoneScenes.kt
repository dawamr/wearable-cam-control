package dev.foldcam.remote.ui.state

/** Layar yang bisa dibuka langsung di perangkat: `--es scene <nama>`. */
fun phoneScenes(foldable: Boolean): Map<String, PhoneUiState> {
    fun of(screen: PhoneScreen) = PhoneUiState(screen, foldable)

    fun session(phase: SessionPhase) = PhoneUiState(PhoneScreen.SessionPanel, foldable, demoSession(phase, foldable))
    val idle = demoSession(SessionPhase.IDLE, foldable)
    return linkedMapOf(
        "onboarding" to of(PhoneScreen.Onboarding(Step.SCREEN_CAPTURE)),
        "onboarding-background" to of(PhoneScreen.Onboarding(Step.BACKGROUND, Step.entries.toSet() - Step.BACKGROUND)),
        "pairing" to of(PhoneScreen.Pairing(SAMPLE_CODE, CODE_SECONDS, SAMPLE_WATCH)),
        "pairing-expired" to of(PhoneScreen.Pairing(SAMPLE_CODE, 0, null)),
        "idle" to session(SessionPhase.IDLE),
        "connecting" to session(SessionPhase.CONNECTING),
        "streaming" to session(SessionPhase.STREAMING),
        "recording" to session(SessionPhase.RECORDING),
        "reconnecting" to session(SessionPhase.RECONNECTING),
        "calibration" to of(PhoneScreen.Calibrate(Calibration(defaultMarkers, idle.posture))),
    )
}
