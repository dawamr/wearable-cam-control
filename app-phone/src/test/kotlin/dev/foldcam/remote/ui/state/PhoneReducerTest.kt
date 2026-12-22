package dev.foldcam.remote.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneReducerTest {
    private fun PhoneUiState.act(vararg actions: PhoneAction) = actions.fold(this, ::reduce)

    private fun onboarding(foldable: Boolean = true) = PhoneUiState(PhoneScreen.Onboarding(Step.SCREEN_CAPTURE), foldable)

    private fun session(
        phase: SessionPhase,
        foldable: Boolean = true,
    ) = PhoneUiState(PhoneScreen.SessionPanel, foldable, demoSession(phase, foldable))

    private val PhoneUiState.phase get() = session.phase

    @Test
    fun onboardingAdvancesOneStepAndEndsAtPairing() {
        val second = onboarding().act(PhoneAction.GrantStep)
        assertEquals(PhoneScreen.Onboarding(Step.ACCESSIBILITY, setOf(Step.SCREEN_CAPTURE)), second.screen)
        val done = Step.entries.fold(onboarding()) { state, _ -> state.act(PhoneAction.GrantStep) }
        assertEquals(PhoneScreen.Pairing(SAMPLE_CODE, CODE_SECONDS, null), done.screen)
    }

    @Test
    fun pairingCodeExpiresAfter120SecondsAndDisablesPair() {
        var state = PhoneUiState(PhoneScreen.Pairing(SAMPLE_CODE, CODE_SECONDS, "Watch"), true)
        repeat(CODE_SECONDS + 5) { state = state.act(PhoneAction.Tick) }
        assertEquals(0, (state.screen as PhoneScreen.Pairing).secondsLeft)
        assertEquals(state, state.act(PhoneAction.Pair))
    }

    @Test
    fun secondStartSessionIsIgnored() {
        val streaming = session(SessionPhase.IDLE).act(PhoneAction.StartSession, PhoneAction.Connected)
        assertEquals(SessionPhase.STREAMING, streaming.phase)
        assertEquals(streaming, streaming.act(PhoneAction.StartSession))
        assertEquals(SessionPhase.IDLE, streaming.act(PhoneAction.EndSession).phase)
    }

    @Test
    fun markerStaysInsideZeroToOne() {
        val state = session(SessionPhase.IDLE).act(PhoneAction.OpenCalibration, PhoneAction.MoveMarker("shutter", 1.4f, -0.2f))
        val marker = (state.screen as PhoneScreen.Calibrate).calibration.markers.first { it.id == "shutter" }
        assertEquals(1f, marker.x)
        assertEquals(0f, marker.y)
    }

    @Test
    fun nonFoldableNeverHasPosture() {
        val state = session(SessionPhase.STREAMING, foldable = false)
        assertNull(state.session.posture)
        val calibrating = state.act(PhoneAction.OpenCalibration, PhoneAction.SelectPosture(Posture.OPEN))
        assertNull((calibrating.screen as PhoneScreen.Calibrate).calibration.posture)
    }

    @Test
    fun sessionKeepsMovingWhileCalibrationIsOpen() {
        val state =
            session(SessionPhase.IDLE)
                .act(PhoneAction.StartSession, PhoneAction.OpenCalibration, PhoneAction.Connected, PhoneAction.Back)
        assertEquals(SessionPhase.STREAMING, state.phase)
    }

    @Test
    fun savedMarkersComeBackPerPosture() {
        fun PhoneUiState.shutterX() =
            (screen as PhoneScreen.Calibrate)
                .calibration.markers
                .first { it.id == "shutter" }
                .x
        val saved =
            session(SessionPhase.IDLE).act(
                PhoneAction.OpenCalibration,
                PhoneAction.MoveMarker("shutter", 0.2f, 0.2f),
                PhoneAction.SaveCalibration,
                PhoneAction.OpenCalibration,
            )
        assertEquals(0.2f, saved.shutterX())
        assertEquals(0.5f, saved.act(PhoneAction.SelectPosture(Posture.OPEN)).shutterX())
        assertEquals(0.2f, saved.act(PhoneAction.SelectPosture(Posture.OPEN), PhoneAction.SelectPosture(Posture.FLEX)).shutterX())
    }

    @Test
    fun backDropsUnsavedMarkers() {
        val state =
            session(SessionPhase.IDLE).act(
                PhoneAction.OpenCalibration,
                PhoneAction.MoveMarker("shutter", 0.2f, 0.2f),
                PhoneAction.Back,
                PhoneAction.OpenCalibration,
            )
        assertEquals(
            0.5f,
            (state.screen as PhoneScreen.Calibrate)
                .calibration.markers
                .first()
                .x,
        )
    }

    @Test
    fun backFromCalibrationReturnsToSameSession() {
        val start = session(SessionPhase.STREAMING)
        assertEquals(start, start.act(PhoneAction.OpenCalibration, PhoneAction.Back))
        // Simpan menambah profil, jadi yang dibandingkan layar dan sesinya.
        val saved = start.act(PhoneAction.OpenCalibration, PhoneAction.SaveCalibration)
        assertEquals(start.screen to start.session, saved.screen to saved.session)
    }
}
