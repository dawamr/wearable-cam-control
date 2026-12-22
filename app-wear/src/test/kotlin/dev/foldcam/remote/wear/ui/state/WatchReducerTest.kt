package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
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
            modes = listOf(CaptureMode.PHOTO, CaptureMode.VIDEO, CaptureMode.PORTRAIT),
            lens = "1×",
            lenses = listOf("0.5×", "1×", "2×"),
        )

    private val video = view.copy(mode = CaptureMode.VIDEO)

    private val WatchUiState.pending get() = (view.shot as? ShotFeedback.Pending)?.request

    /** Jawaban HP untuk permintaan yang sedang ditunggu. */
    private fun WatchUiState.answered(failure: FailReason? = null) =
        act(WatchAction.ShotResult((view.shot as ShotFeedback.Pending).id, failure))

    private fun read(
        mode: CameraMode = CameraMode.PHOTO,
        recording: Int? = null,
        lenses: List<String> = listOf("0.5", "1", "2"),
        lens: String? = "1",
        modes: List<CameraMode> = listOf(CameraMode.PHOTO, CameraMode.VIDEO, CameraMode.PORTRAIT),
    ) = WatchAction.CameraRead(ControlMessage.Camera(true, mode, modes, lenses, lens, recording))

    private val closed = WatchAction.CameraRead(ControlMessage.Camera(open = false))

    private fun ready(view: Viewfinder = this.view): WatchUiState = WatchUiState.Ready(view)

    private fun WatchUiState.act(vararg actions: WatchAction) = actions.fold(this, ::reduce)

    private val WatchUiState.view get() = (this as WatchUiState.Ready).view

    @Test
    fun timerTogglesOffAndThreeSeconds() {
        val on = ready().act(WatchAction.CycleTimer)

        assertEquals(TimerSetting.S3, on.view.timer)
        assertEquals(TimerSetting.OFF, on.act(WatchAction.CycleTimer).view.timer)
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
        assertEquals(ShotFeedback.Pending(1), state.view.shot)
    }

    @Test
    fun cancelCountdownTakesNoPhoto() {
        val state = ready().act(WatchAction.CycleTimer, WatchAction.Shutter, WatchAction.CancelCountdown, WatchAction.Tick)
        assertNull(state.view.countdown)
        assertNull(state.view.shot)
    }

    @Test
    fun videoShutterAsksToStartThenStop() {
        val asked = ready(video).act(WatchAction.Shutter)
        assertEquals(CameraRequest.Record(on = true), asked.pending)
        assertNull("belum merekam sampai HP membuktikannya", asked.view.recordingSeconds)

        val recording = asked.answered()
        assertEquals(0, recording.view.recordingSeconds)
        assertNull(recording.view.shot)

        val stopping = recording.act(WatchAction.Shutter)
        assertEquals(CameraRequest.Record(on = false), stopping.pending)
        assertNull(stopping.answered().view.recordingSeconds)
    }

    @Test
    fun theRecordingClockComesFromThePhone() {
        val asked = ready(video).act(WatchAction.Shutter, read(CameraMode.VIDEO, recording = 4))

        assertEquals(4, asked.view.recordingSeconds)
        assertEquals("jam yang sudah jalan tidak diulang dari nol", 4, asked.answered().view.recordingSeconds)
        assertNull(
            asked
                .answered()
                .act(read(CameraMode.VIDEO))
                .view.recordingSeconds,
        )
    }

    @Test
    fun stoppingNeedsNoCountdown() {
        val state = ready(video.copy(timer = TimerSetting.S3, recordingSeconds = 5)).act(WatchAction.Shutter)

        assertNull(state.view.countdown)
        assertEquals(CameraRequest.Record(on = false), state.pending)
    }

    @Test
    fun timerAndModeAreLockedWhileRecordingButLensIsNot() {
        val recording = ready(video.copy(recordingSeconds = 2))
        assertEquals(recording, recording.act(WatchAction.CycleTimer, WatchAction.NextMode, WatchAction.PreviousMode))

        val zooming = recording.act(WatchAction.NextLens)
        assertEquals(CameraRequest.Lens("2×"), zooming.pending)
        assertEquals("2×", zooming.view.shownLens)
        val zoomed = zooming.answered()
        assertEquals("2×", zoomed.view.lens)
        assertEquals(2, zoomed.view.recordingSeconds)
    }

    @Test
    fun aModeRequestShowsItsTargetUntilItFails() {
        val asked = ready().act(WatchAction.NextMode)
        assertEquals(CameraRequest.Mode(CaptureMode.VIDEO), asked.pending)
        assertEquals(CaptureMode.VIDEO, asked.view.shownMode)
        assertEquals(CaptureMode.PHOTO, asked.view.mode)
        assertEquals("satu permintaan sekaligus", asked, asked.act(WatchAction.Shutter, WatchAction.NextLens))

        val failed = asked.answered(FailReason.NOT_CHANGED)
        assertEquals(CaptureMode.PHOTO, failed.view.shownMode)
        assertEquals(ShotFeedback.Failed(1, FailReason.NOT_CHANGED), failed.view.shot)

        assertEquals(CaptureMode.VIDEO, asked.answered().view.mode)
    }

    @Test
    fun modeAndLensWrapAround() {
        assertEquals(CaptureMode.PORTRAIT, ready().act(WatchAction.PreviousMode).view.shownMode)
        assertEquals("0.5×", ready(view.copy(lens = "2×")).act(WatchAction.NextLens).view.shownLens)
    }

    @Test
    fun aSingleLensCannotBeCycled() {
        val state = ready(view.copy(lens = "1×", lenses = listOf("1×")))

        assertEquals(state, state.act(WatchAction.NextLens))
    }

    @Test
    fun otherModeHasNoShutterAndReturnsToPhoto() {
        val other = ready().act(read(CameraMode.OTHER))
        assertEquals(other, other.act(WatchAction.Shutter))

        listOf(WatchAction.NextMode, WatchAction.PreviousMode).forEach {
            assertEquals(CameraRequest.Mode(CaptureMode.PHOTO), other.act(it).pending)
        }
    }

    @Test
    fun theCameraDecidesWhichControlsExist() {
        val full = ready().act(read(CameraMode.PORTRAIT, lenses = listOf("1", "2"), lens = "2"))
        assertEquals(CaptureMode.PORTRAIT, full.view.mode)
        assertEquals(listOf("1×", "2×"), full.view.lenses)
        assertEquals("2×", full.view.lens)
        assertEquals(Feature.entries.toSet(), full.view.features)

        val plain = ready().act(read(modes = emptyList(), lenses = emptyList(), lens = null))
        assertEquals(setOf(Feature.TIMER), plain.view.features)

        val unselected = ready().act(read(lens = null))
        assertEquals("tanpa lensa terpilih tidak ada chip kosong", false, Feature.LENS in unselected.view.features)
    }

    @Test
    fun closedCameraKeepsTheClockAndRefusesTheShutter() {
        val state = ready().act(read(CameraMode.VIDEO, recording = 7), closed)

        assertEquals(false, state.view.cameraOpen)
        assertEquals(7, state.view.recordingSeconds)
        assertEquals(CaptureMode.VIDEO, state.view.mode)
        assertEquals(listOf("0.5×", "1×", "2×"), state.view.lenses)
        assertEquals(state, state.act(WatchAction.Shutter, WatchAction.NextMode, WatchAction.NextLens))
        assertEquals(true, state.act(read(CameraMode.VIDEO, recording = 9)).view.cameraOpen)
    }

    @Test
    fun aChangedCameraCancelsTheCountdown() {
        val counting = ready(video.copy(timer = TimerSetting.S3)).act(WatchAction.Shutter)

        assertEquals(3, counting.act(read(CameraMode.VIDEO)).view.countdown)
        listOf(closed, read(CameraMode.PHOTO), read(CameraMode.VIDEO, recording = 0)).forEach {
            val after = counting.act(it, WatchAction.Tick, WatchAction.Tick, WatchAction.Tick)
            assertNull(after.view.countdown)
            assertNull("tidak ada yang dikirim", after.view.shot)
        }
    }

    @Test
    fun linkLossAndReconnectKeepRecordingAndTimer() {
        val lost = ready().act(WatchAction.CycleTimer, WatchAction.Shutter, WatchAction.LinkLost)
        assertNull((lost as WatchUiState.Disconnected).last.countdown)
        val back = lost.act(WatchAction.Reconnect, WatchAction.Connected(blankViewfinder))
        assertNull(back.view.shot)
        assertEquals(TimerSetting.S3, back.view.timer)

        val filming = ready(video.copy(recordingSeconds = 8)).act(WatchAction.LinkLost)
        assertEquals(8, (filming as WatchUiState.Disconnected).last.recordingSeconds)
        val away = filming.act(WatchAction.Suspended)
        val again = away.act(WatchAction.Connected(blankViewfinder))
        assertEquals(8, again.view.recordingSeconds)
        assertEquals(CaptureMode.VIDEO, again.view.mode)
        assertNull(again.act(read(CameraMode.VIDEO)).view.recordingSeconds)
    }

    @Test
    fun captureActionsAreIgnoredWhenDisconnected() {
        val lost = ready().act(WatchAction.LinkLost)
        assertEquals(lost, lost.act(WatchAction.Shutter, WatchAction.Tick, WatchAction.CycleTimer, WatchAction.NextMode))
    }

    @Test
    fun shutterIsIgnoredWhileAShotIsPending() {
        val twice = ready().act(WatchAction.Shutter, WatchAction.Shutter)
        assertEquals(ShotFeedback.Pending(1), twice.view.shot)
        assertEquals(twice, twice.act(WatchAction.ClearShot))
    }

    @Test
    fun eachPhotoHasItsOwnResult() {
        val first = ready().act(WatchAction.Shutter, WatchAction.ShotResult(1, null))
        assertEquals(ShotFeedback.Taken(1), first.view.shot)
        val second = first.act(WatchAction.Shutter)
        assertEquals(ShotFeedback.Pending(2), second.view.shot)
        assertEquals(second, second.act(WatchAction.ShotResult(1, null)))
        val failed = second.act(WatchAction.ShotResult(2, FailReason.NO_REPLY))
        assertEquals(ShotFeedback.Failed(2, FailReason.NO_REPLY), failed.view.shot)
    }

    @Test
    fun aFailedConnectionDoesNotSpinForever() {
        val failed = ready().act(WatchAction.LinkLost, WatchAction.Reconnect, WatchAction.LinkLost)
        assertEquals(LinkProblem.CONNECT_FAILED, (failed as WatchUiState.Disconnected).problem)
        // Sesudah pairing belum ada keadaan lama; gagal menyambung tetap bukan "belum dipasangkan".
        val fresh: WatchUiState = WatchUiState.Connecting(TransportKind.BLUETOOTH)
        assertEquals(LinkProblem.CONNECT_FAILED, (fresh.act(WatchAction.LinkLost) as WatchUiState.Disconnected).problem)
        assertEquals(WatchUiState.Unpaired, fresh.act(WatchAction.NotPaired))
    }

    @Test
    fun unpairedWatchCanBeOfferedACode() {
        val unpaired: WatchUiState = WatchUiState.Unpaired
        assertEquals(WatchUiState.Pairing("111222"), unpaired.act(WatchAction.PairingOffered("111222")))
    }

    @Test
    fun reconnectingTakesTheStateReportedByThePhone() {
        val stillFilming = view.copy(mode = CaptureMode.VIDEO, recordingSeconds = 9)
        val back = ready().act(WatchAction.LinkLost, WatchAction.Reconnect, WatchAction.Connected(stillFilming))
        assertEquals(9, back.view.recordingSeconds)
    }

    @Test
    fun pairingWaitsForThePhoneThenConnects() {
        val pairing: WatchUiState = WatchUiState.Pairing("482913")
        val waiting = pairing.act(WatchAction.ConfirmPairing)

        assertEquals(WatchUiState.Pairing("482913", waiting = true), waiting)
        assertEquals(WatchUiState.Connecting(TransportKind.BLUETOOTH), waiting.act(WatchAction.Paired))
        assertEquals(WatchUiState.Unpaired, waiting.act(WatchAction.LinkLost))
        assertEquals(WatchUiState.Unpaired, pairing.act(WatchAction.CancelPairing))
    }

    @Test
    fun anOfferInterruptsConnectingAndDisconnected() {
        val connecting: WatchUiState = WatchUiState.Connecting(TransportKind.BLUETOOTH)
        val lost = ready().act(WatchAction.LinkLost)

        listOf(connecting, lost).forEach {
            assertEquals(WatchUiState.Pairing("111222"), it.act(WatchAction.PairingOffered("111222")))
        }
    }

    @Test
    fun anEndedSessionKeepsItsReason() {
        val ended = ready().act(WatchAction.Shutter, WatchAction.LinkEnded(LinkProblem.SESSION_ENDED))

        assertEquals(LinkProblem.SESSION_ENDED, (ended as WatchUiState.Disconnected).problem)
        assertEquals(true, ended.shotUnconfirmed)
        assertEquals(ended, ended.act(WatchAction.LinkLost))
    }

    @Test
    fun onlyAPendingPhotoIsReportedAsUnconfirmed() {
        val recording = ready(video.copy(recordingSeconds = 3)).act(WatchAction.Shutter, WatchAction.LinkLost)
        val zooming = ready().act(WatchAction.NextLens, WatchAction.LinkLost)

        assertEquals(false, (recording as WatchUiState.Disconnected).shotUnconfirmed)
        assertEquals(false, (zooming as WatchUiState.Disconnected).shotUnconfirmed)
    }

    @Test
    fun aPendingRecordCommandIsReportedAsUnconfirmed() {
        fun WatchUiState.lostAfterShutter() = act(WatchAction.Shutter, WatchAction.LinkLost) as WatchUiState.Disconnected

        assertEquals(true, ready(video).lostAfterShutter().recordingUnconfirmed)
        assertEquals(true, ready(video.copy(recordingSeconds = 3)).lostAfterShutter().recordingUnconfirmed)
        assertEquals(false, ready().lostAfterShutter().recordingUnconfirmed)
    }

    @Test
    fun theScreenIsHeldForPreviewAndForTwoMinutesOfPairing() {
        assertEquals(Long.MAX_VALUE, ready().screenHoldMs)
        assertEquals(120_000L, WatchUiState.Pairing("482913").screenHoldMs)
        assertEquals(120_000L, WatchUiState.Pairing("482913", waiting = true).screenHoldMs)
        assertNull(WatchUiState.Unpaired.screenHoldMs)
        assertNull(WatchUiState.Connecting(TransportKind.BLUETOOTH).screenHoldMs)
        assertNull(ready().act(WatchAction.LinkLost).screenHoldMs)
    }

    // 0 berarti belum dilaporkan, bukan baterai habis.
    @Test
    fun onlyALowReportedPhoneBatteryIsShown() {
        fun shown(percent: Int) = view.copy(phoneBattery = percent).lowBattery

        assertNull(shown(0))
        assertEquals(1, shown(1))
        assertEquals(20, shown(20))
        assertNull(shown(21))
    }
}
