package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchReducerTest {
    private val view =
        Viewfinder(
            transport = TransportKind.WIFI,
            fps = 28,
            phoneBattery = 76,
            mode = CaptureMode.PHOTO,
            modes = CaptureMode.entries,
            lens = "1×",
            lenses = listOf("0.6×", "1×", "3×"),
        )

    private fun ready(view: Viewfinder = this.view): WatchUiState = WatchUiState.Ready(view)

    private fun WatchUiState.act(vararg actions: WatchAction) = actions.fold(this, ::reduce)

    private val WatchUiState.view get() = (this as WatchUiState.Ready).view

    @Test
    fun timerCyclesOffThreeFiveTenOff() {
        var state = ready()
        val seen =
            List(4) {
                state = state.act(WatchAction.CycleTimer)
                state.view.timer
            }
        assertEquals(listOf(TimerSetting.S3, TimerSetting.S5, TimerSetting.S10, TimerSetting.OFF), seen)
    }

    @Test
    fun shutterWithTimerStartsOneCountdown() {
        val state = ready().act(WatchAction.CycleTimer, WatchAction.Shutter, WatchAction.Tick, WatchAction.Shutter)
        assertEquals(2, state.view.countdown)
    }

    @Test
    fun countdownEndsInOnePhoto() {
        val state = ready().act(WatchAction.CycleTimer, WatchAction.Shutter, WatchAction.Tick, WatchAction.Tick, WatchAction.Tick)
        assertNull(state.view.countdown)
        assertEquals(ShotFeedback.Taken, state.view.shot)
    }

    @Test
    fun cancelCountdownTakesNoPhoto() {
        val state = ready().act(WatchAction.CycleTimer, WatchAction.Shutter, WatchAction.CancelCountdown, WatchAction.Tick)
        assertNull(state.view.countdown)
        assertNull(state.view.shot)
    }

    @Test
    fun videoShutterStartsAndStopsRecording() {
        val recording = ready(view.copy(mode = CaptureMode.VIDEO)).act(WatchAction.Shutter)
        assertEquals(0, recording.view.recordingSeconds)
        val later = recording.act(WatchAction.Tick)
        assertEquals(1, later.view.recordingSeconds)
        assertNull(later.act(WatchAction.Shutter).view.recordingSeconds)
    }

    @Test
    fun timerModeAndLensAreLockedWhileRecording() {
        val recording = ready(view.copy(mode = CaptureMode.VIDEO)).act(WatchAction.Shutter)
        assertEquals(recording, recording.act(WatchAction.CycleTimer, WatchAction.NextMode, WatchAction.NextLens))
    }

    @Test
    fun modeAndLensWrapAround() {
        assertEquals(CaptureMode.PORTRAIT, ready().act(WatchAction.PreviousMode).view.mode)
        assertEquals("0.6×", ready(view.copy(lens = "3×")).act(WatchAction.NextLens).view.lens)
    }

    @Test
    fun linkLostDropsCountdownAndRecording() {
        val lost = ready().act(WatchAction.CycleTimer, WatchAction.Shutter, WatchAction.LinkLost)
        val last = (lost as WatchUiState.Disconnected).last
        assertNull(last.countdown)
        val back = lost.act(WatchAction.Reconnect, WatchAction.Connected)
        assertNull(back.view.shot)
        assertEquals(TimerSetting.S3, back.view.timer)

        val filming = ready(view.copy(mode = CaptureMode.VIDEO)).act(WatchAction.Shutter, WatchAction.LinkLost)
        assertNull((filming as WatchUiState.Disconnected).last.recordingSeconds)
    }

    @Test
    fun captureActionsAreIgnoredWhenDisconnected() {
        val lost = ready().act(WatchAction.LinkLost)
        assertEquals(lost, lost.act(WatchAction.Shutter, WatchAction.Tick, WatchAction.CycleTimer, WatchAction.NextMode))
    }

    @Test
    fun pairingLeadsToConnectingOrBackToUnpaired() {
        val pairing: WatchUiState = WatchUiState.Pairing("482913")
        assertEquals(WatchUiState.Connecting(TransportKind.WIFI), pairing.act(WatchAction.ConfirmPairing))
        assertEquals(WatchUiState.Unpaired, pairing.act(WatchAction.CancelPairing))
    }
}
