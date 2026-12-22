package dev.foldcam.remote.wear.session

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.wear.ui.state.CaptureMode
import dev.foldcam.remote.wear.ui.state.FailReason
import dev.foldcam.remote.wear.ui.state.ShotFeedback
import dev.foldcam.remote.wear.ui.state.TimerSetting
import dev.foldcam.remote.wear.ui.state.WatchAction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RealWatchCameraTest : RealWatchSourceFixture() {
    @Test
    fun noReplyWithinFourSecondsIsAFailure() =
        runTest {
            val source = source()

            source.shoot()
            advanceTimeBy(3_900)
            assertEquals(ShotFeedback.Pending(1), source.view.shot)
            advanceTimeBy(200)

            assertEquals(ShotFeedback.Failed(1, FailReason.NO_REPLY), source.view.shot)
        }

    @Test
    fun aLateReplyAfterTheTimeoutIsIgnored() =
        runTest {
            val source = source()
            says(camera(CameraMode.VIDEO))
            source.shoot()
            advanceTimeBy(4_100)

            says(ControlMessage.CommandOk("id0"))

            assertEquals(ShotFeedback.Failed(1, FailReason.NO_REPLY), source.view.shot)
            assertEquals(null, source.view.recordingSeconds)
        }

    @Test
    fun aCameraMessageShowsModeLensAndRecording() =
        runTest {
            val source = source()

            says(camera(CameraMode.VIDEO, recording = 7))

            assertEquals(CaptureMode.VIDEO, source.view.mode)
            assertEquals("1×", source.view.lens)
            assertEquals(listOf("0.5×", "1×", "2×"), source.view.lenses)
            assertEquals(7, source.view.recordingSeconds)
            advanceTimeBy(3_000)
            assertEquals("durasi hanya dari HP", 7, source.view.recordingSeconds)
        }

    @Test
    fun videoShutterSendsRecordOnThenOff() =
        runTest {
            val source = source()
            says(camera(CameraMode.VIDEO))

            source.shoot()
            says(ControlMessage.CommandOk("id0"))
            source.shoot()

            assertEquals(
                listOf(ControlMessage.Record("id0", true), ControlMessage.Record("id1", false)),
                links.single().commands,
            )
        }

    @Test
    fun modeAndLensSendTheirCommands() =
        runTest {
            val source = source()
            says(camera())

            source.dispatch(WatchAction.NextMode)
            says(ControlMessage.CommandFailed("id0", "not_confirmed"))
            assertEquals(ShotFeedback.Failed(1, FailReason.NOT_CHANGED), source.view.shot)
            assertEquals(CaptureMode.PHOTO, source.view.shownMode)
            source.dispatch(WatchAction.NextLens)

            assertEquals(
                listOf(ControlMessage.SetMode("id0", CameraMode.VIDEO), ControlMessage.SetLens("id1", "2")),
                links.single().commands,
            )
        }

    @Test
    fun theCountdownSendsOneCommandAtZero() =
        runTest {
            val source = source()
            says(camera())
            source.dispatch(WatchAction.CycleTimer)

            source.shoot()
            advanceTimeBy(2_900)
            assertEquals(1, source.view.countdown)
            assertTrue(links.single().commands.isEmpty())
            advanceTimeBy(200)

            assertEquals(listOf(ControlMessage.Shutter("id0")), links.single().commands)
            assertEquals(null, source.view.countdown)
        }

    @Test
    fun aCancelledOrInterruptedCountdownSendsNothing() =
        runTest {
            val source = source()
            says(camera())
            source.dispatch(WatchAction.CycleTimer)

            source.shoot()
            advanceTimeBy(1_500)
            source.dispatch(WatchAction.CancelCountdown)
            advanceTimeBy(2_000)
            says(camera())

            source.shoot()
            advanceTimeBy(1_500)
            says(ControlMessage.Camera(open = false))
            advanceTimeBy(2_000)
            says(camera())

            source.shoot()
            advanceTimeBy(1_500)
            links.single().events.lost()
            advanceTimeBy(4_000)

            assertTrue(links.all { it.commands.isEmpty() })
        }

    @Test
    fun reconnectKeepsTheTimerAndShowsThePhonesRecording() =
        runTest {
            val source = source()
            says(camera(CameraMode.VIDEO))
            source.dispatch(WatchAction.CycleTimer)
            says(camera(CameraMode.VIDEO, recording = 3))

            links.single().events.lost()
            assertEquals(3, source.lost.last.recordingSeconds)
            source.dispatch(WatchAction.Reconnect)
            says(camera(CameraMode.VIDEO, recording = 12))

            assertEquals(2, links.size)
            assertEquals(TimerSetting.S3, source.view.timer)
            assertEquals(12, source.view.recordingSeconds)
        }

    @Test
    fun aSwitchedOffAccessibilityServiceIsToldApartFromAClosedCamera() =
        runTest {
            val source = source()

            says(ControlMessage.Camera(open = false, serviceOff = true))
            assertFalse(source.view.cameraOpen)
            assertTrue(source.view.serviceOff)

            says(ControlMessage.Camera(open = false))
            assertFalse(source.view.serviceOff)
            says(camera())
            assertTrue(source.view.cameraOpen)
        }

    @Test
    fun calibrationAndAccessibilityRefusalsHaveTheirOwnReason() =
        runTest {
            val source = source()
            says(camera())

            source.shoot()
            says(ControlMessage.CommandFailed("id0", "calibrating"))
            assertEquals(ShotFeedback.Failed(1, FailReason.CALIBRATING), source.view.shot)
            source.shoot()
            says(ControlMessage.CommandFailed("id1", "accessibility_off"))
            assertEquals(ShotFeedback.Failed(2, FailReason.SERVICE_OFF), source.view.shot)
        }

    @Test
    fun aCoveredCameraHasItsOwnReason() =
        runTest {
            val source = source()
            says(camera())

            source.shoot()
            says(ControlMessage.CommandFailed("id0", "covered"))

            assertEquals(ShotFeedback.Failed(1, FailReason.COVERED), source.view.shot)
        }

    @Test
    fun aHiddenLensHasItsOwnReason() =
        runTest {
            val source = source()
            says(camera())

            source.shoot()
            says(ControlMessage.CommandFailed("id0", "lens_hidden"))

            assertEquals(ShotFeedback.Failed(1, FailReason.LENS_HIDDEN), source.view.shot)
        }
}
