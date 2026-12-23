package dev.wearcam.remote.ui.state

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
        assertEquals(PhoneScreen.Pairing(null, CODE_SECONDS, null), done.screen)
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
    fun openingCalibrationShowsItsStatus() {
        val idle = session(SessionPhase.IDLE)
        assertEquals(PhoneScreen.Calibrate(calibrated = false), idle.act(PhoneAction.OpenCalibration).screen)

        val calibrated = idle.act(PhoneAction.CalibrationChanged(true), PhoneAction.OpenCalibration)
        assertEquals(PhoneScreen.Calibrate(calibrated = true), calibrated.screen)
    }

    @Test
    fun calibrationChangesUpdateTheScreen() {
        val open = session(SessionPhase.IDLE).act(PhoneAction.OpenCalibration)
        val saved = open.act(PhoneAction.CalibrationChanged(true))
        assertEquals(PhoneScreen.Calibrate(calibrated = true), saved.screen)
        assertEquals(PhoneScreen.Calibrate(calibrated = false), saved.act(PhoneAction.CalibrationChanged(false)).screen)

        val elsewhere = session(SessionPhase.IDLE).act(PhoneAction.CalibrationChanged(true))
        assertEquals("tidak membuka layar sendiri", PhoneScreen.SessionPanel, elsewhere.screen)
    }

    @Test
    fun sessionKeepsMovingWhileCalibrationIsOpen() {
        val state =
            session(SessionPhase.IDLE)
                .act(PhoneAction.StartSession, PhoneAction.OpenCalibration, PhoneAction.Connected, PhoneAction.Back)
        assertEquals(SessionPhase.STREAMING, state.phase)
    }

    @Test
    fun backReturnsToTheSameSession() {
        val start = session(SessionPhase.STREAMING)
        assertEquals(start, start.act(PhoneAction.OpenCalibration, PhoneAction.Back))
    }

    private val allSteps = Step.entries.toSet()

    @Test
    fun unpairedPhoneShowsPairingAfterPermissions() {
        val unpaired = onboarding().act(PhoneAction.PermissionsRead(allSteps))
        assertEquals(PhoneScreen.Pairing(null, CODE_SECONDS, null), unpaired.screen)

        val paired = onboarding().act(PhoneAction.PairedChanged("Watch"), PhoneAction.PermissionsRead(allSteps))
        assertEquals(PhoneScreen.SessionPanel, paired.screen)
    }

    @Test
    fun forgettingReturnsToPairing() {
        val paired = session(SessionPhase.STREAMING).act(PhoneAction.PairedChanged("Watch"))
        val forgotten = paired.act(PhoneAction.ForgetWatch)

        assertNull(forgotten.pairedWatch)
        assertEquals(PhoneScreen.Pairing(null, CODE_SECONDS, null), forgotten.screen)
    }

    @Test
    fun expiredCodeCannotPair() {
        var state = PhoneUiState(PhoneScreen.Pairing(SAMPLE_CODE, 1, "Watch"), true)
        state = state.act(PhoneAction.Tick, PhoneAction.Pair)

        assertEquals(PhoneScreen.Pairing(SAMPLE_CODE, 0, "Watch"), state.screen)
    }

    @Test
    fun pairWaitsForTheWatchAndResetsWhenItLeaves() {
        val searching = PhoneUiState(PhoneScreen.Pairing(null, CODE_SECONDS, null), true)
        val waiting = searching.act(PhoneAction.WatchFound("Watch", SAMPLE_CODE), PhoneAction.Pair)
        assertEquals(PhoneScreen.Pairing(SAMPLE_CODE, CODE_SECONDS, "Watch", waiting = true), waiting.screen)

        assertEquals(searching.screen, waiting.act(PhoneAction.WatchLost).screen)
        assertEquals(PhoneScreen.SessionPanel, waiting.act(PhoneAction.PairedChanged("Watch")).screen)
    }

    @Test
    fun forgettingAsksFirst() {
        val paired = session(SessionPhase.STREAMING).act(PhoneAction.PairedChanged("Watch"))
        val asked = paired.act(PhoneAction.AskForgetWatch)

        assertEquals(true to "Watch", asked.askingForget to asked.pairedWatch)
        assertEquals(paired, asked.act(PhoneAction.KeepWatch))
        val forgotten = asked.act(PhoneAction.ForgetWatch)
        assertEquals(PhoneScreen.Pairing(null, CODE_SECONDS, null), forgotten.screen)
        assertEquals(false, forgotten.askingForget)
        assertEquals(false, asked.act(PhoneAction.PairedChanged(null)).askingForget)
    }

    @Test
    fun forgetIsNotAskedWithoutAWatch() {
        val unpaired = session(SessionPhase.IDLE)

        assertEquals(unpaired, unpaired.act(PhoneAction.AskForgetWatch))
    }

    @Test
    fun onlyTheBackgroundStepCanBeSkipped() {
        val accessibility = PhoneUiState(PhoneScreen.Onboarding(Step.ACCESSIBILITY), true)
        assertEquals(accessibility, accessibility.act(PhoneAction.SkipStep))

        val background = PhoneUiState(PhoneScreen.Onboarding(Step.BACKGROUND), true)
        assertEquals(PhoneScreen.Pairing(null, CODE_SECONDS, null), background.act(PhoneAction.SkipStep).screen)
    }

    @Test
    fun aSkippedStepDoesNotHoldOnboardingAndStaysOfferedUntilAllowed() {
        val skipped = setOf(Step.BACKGROUND)
        val rest = Step.entries.toSet() - skipped
        val paired = onboarding().act(PhoneAction.PairedChanged("Watch"))

        val panel = paired.act(PhoneAction.PermissionsRead(rest, skipped))
        assertEquals(PhoneScreen.SessionPanel, panel.screen)
        assertEquals(true, panel.backgroundSkipped)

        val allowed = panel.act(PhoneAction.PermissionsRead(Step.entries.toSet(), skipped))
        assertEquals(false, allowed.backgroundSkipped)
    }
}
