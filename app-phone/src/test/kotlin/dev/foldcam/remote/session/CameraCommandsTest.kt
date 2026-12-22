package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.CameraMode.OTHER
import dev.foldcam.remote.protocol.CameraMode.PHOTO
import dev.foldcam.remote.protocol.CameraMode.PORTRAIT
import dev.foldcam.remote.protocol.CameraMode.VIDEO
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.ControlMessage.Camera
import dev.foldcam.remote.protocol.FailureReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private fun camera(
    mode: CameraMode = PHOTO,
    lens: String? = "1",
    recording: Int? = null,
) = Camera(true, mode, listOf(PHOTO, VIDEO, PORTRAIT), listOf("0.5", "1", "2"), lens, recording)

private val CLOSED = Camera(open = false)

/** [reads] dipakai berurutan; yang terakhir diulang. */
private class FakeCamera(
    vararg reads: Camera,
) : CameraPort {
    private val reads = ArrayDeque(reads.toList())
    var polls = 0
    val presses = mutableListOf<String>()
    var failure: String? = null
    override var calibrating = false

    override fun read(): Camera {
        polls++
        return if (reads.size > 1) reads.removeFirst() else reads.first()
    }

    override fun shutter() = press("shutter")

    override fun tapMode(target: CameraMode) = press("mode $target")

    override fun tapLens(lens: String) = press("lens $lens")

    private fun press(what: String): String? {
        presses += what
        return failure
    }
}

private fun FakeCamera.run(command: ControlMessage.Command) = CameraCommands(this, sleep = {}).run(command)

private val SHOOT = ControlMessage.Shutter("a")
private val START = ControlMessage.Record("a", true)
private val STOP = ControlMessage.Record("a", false)

private fun mode(target: CameraMode) = ControlMessage.SetMode("a", target)

class CameraCommandsTest {
    @Test
    fun photoPressesTheShutterInPhotoAndPortrait() {
        listOf(PHOTO, PORTRAIT).forEach {
            val fake = FakeCamera(camera(it))

            assertNull(fake.run(SHOOT))
            assertEquals(listOf("shutter"), fake.presses)
        }
    }

    @Test
    fun aFailedPressKeepsItsReason() {
        val fake = FakeCamera(camera()).apply { failure = "gesture_rejected" }

        assertEquals("gesture_rejected", fake.run(SHOOT))
    }

    @Test
    fun photoIsRefusedInVideoAndOtherModes() {
        listOf(VIDEO, OTHER).forEach {
            val fake = FakeCamera(camera(it))

            assertEquals(FailureReason.WRONG_MODE, fake.run(SHOOT))
            assertEquals(emptyList<String>(), fake.presses)
        }
    }

    @Test
    fun recordOnPressesAndWaitsForTheClock() {
        val fake = FakeCamera(camera(VIDEO), camera(VIDEO), camera(VIDEO, recording = 0))

        assertNull(fake.run(START))
        assertEquals(listOf("shutter"), fake.presses)
        assertEquals(3, fake.polls)
    }

    @Test
    fun recordOutsideVideoIsRefused() {
        val fake = FakeCamera(camera(PHOTO))

        assertEquals(FailureReason.WRONG_MODE, fake.run(START))
        assertEquals(emptyList<String>(), fake.presses)
    }

    @Test
    fun recordOnWhileRecordingPressesNothing() {
        val fake = FakeCamera(camera(VIDEO, recording = 4))

        assertNull(fake.run(START))
        assertEquals(emptyList<String>(), fake.presses)
    }

    @Test
    fun recordOffWhileIdlePressesNothing() {
        val fake = FakeCamera(camera(VIDEO))

        assertNull(fake.run(STOP))
        assertEquals(emptyList<String>(), fake.presses)
    }

    @Test
    fun cameraLeavingWhileConfirmingStopIsAFailure() {
        val fake = FakeCamera(camera(VIDEO, recording = 4), CLOSED)

        assertEquals(FailureReason.CAMERA_NOT_FOREGROUND, fake.run(STOP))
    }

    @Test
    fun anUnreadableFrameWhileConfirmingIsWaitedOut() {
        val fake = FakeCamera(camera(VIDEO, recording = 4), CLOSED, camera(VIDEO))

        assertNull(fake.run(STOP))
        assertEquals(listOf("shutter"), fake.presses)
    }

    @Test
    fun anUnconfirmedRecordIsReportedAfterTheBudget() {
        val fake = FakeCamera(camera(VIDEO))

        assertEquals(FailureReason.NOT_CONFIRMED, fake.run(START))
        assertEquals("satu bacaan awal lalu 25 polls", 26, fake.polls)
    }

    @Test
    fun modeStepsThroughAVisibleTitle() {
        // Portrait tergeser keluar: tekanan pertama sampai ke Foto, yang kedua ke Portrait.
        val fake = FakeCamera(camera(OTHER), camera(PHOTO), camera(PORTRAIT))

        assertNull(fake.run(mode(PORTRAIT)))
        assertEquals(listOf("mode PORTRAIT", "mode PORTRAIT"), fake.presses)
    }

    @Test
    fun aScreenBetweenTwoModesIsNotAChange() {
        val fake = FakeCamera(camera(PHOTO), camera(OTHER), camera(VIDEO))

        assertNull(fake.run(mode(VIDEO)))
        assertEquals(listOf("mode VIDEO"), fake.presses)
    }

    @Test
    fun modeGivesUpAfterThreePresses() {
        val fake = FakeCamera(camera(OTHER), camera(PHOTO), camera(VIDEO), camera(PHOTO))

        assertEquals(FailureReason.NOT_CONFIRMED, fake.run(mode(PORTRAIT)))
        assertEquals(3, fake.presses.size)
    }

    @Test
    fun modeIsLockedWhileRecording() {
        val fake = FakeCamera(camera(VIDEO, recording = 1))

        assertEquals(FailureReason.WRONG_MODE, fake.run(mode(PHOTO)))
        assertEquals(emptyList<String>(), fake.presses)
    }

    @Test
    fun selectedLensPressesNothing() {
        val fake = FakeCamera(camera(lens = "2"))

        assertNull(fake.run(ControlMessage.SetLens("a", "2")))
        assertEquals(emptyList<String>(), fake.presses)
    }

    @Test
    fun lensWaitsForTheChipToBeSelected() {
        val fake = FakeCamera(camera(), camera(), camera(lens = "0.5"))

        assertNull(fake.run(ControlMessage.SetLens("a", "0.5")))
        assertEquals(listOf("lens 0.5"), fake.presses)
    }

    @Test
    fun nothingIsPressedWhileCalibrating() {
        val fake = FakeCamera(camera()).apply { calibrating = true }

        assertEquals(FailureReason.CALIBRATING, fake.run(SHOOT))
        assertEquals(emptyList<String>(), fake.presses)
    }

    @Test
    fun aClosedCameraIsRefused() {
        val fake = FakeCamera(CLOSED)

        listOf(SHOOT, START, STOP, mode(VIDEO), ControlMessage.SetLens("a", "1")).forEach {
            assertEquals(FailureReason.CAMERA_NOT_FOREGROUND, fake.run(it))
        }
        assertEquals(emptyList<String>(), fake.presses)
    }

    @Test
    fun aSwitchedOffServiceSaysSoInsteadOfCameraClosed() {
        val fake = FakeCamera(Camera(open = false, serviceOff = true))

        assertEquals(FailureReason.ACCESSIBILITY_OFF, fake.run(SHOOT))
        assertEquals(emptyList<String>(), fake.presses)
    }
}
