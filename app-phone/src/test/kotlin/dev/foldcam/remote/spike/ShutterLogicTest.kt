package dev.foldcam.remote.spike

import dev.foldcam.remote.protocol.ControlMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShutterLogicTest {
    @Test
    fun onlyTheOppoCameraCountsAsForeground() {
        assertTrue(isCameraForeground("com.oplus.camera"))
        assertFalse(isCameraForeground("com.whatsapp"))
        assertFalse(isCameraForeground("com.oplus.camera.evil"))
        assertFalse(isCameraForeground(null))
    }

    @Test
    fun theFlymeCameraCountsAsForeground() {
        assertTrue(isCameraForeground("com.flyme.bxcamera"))
    }

    @Test
    fun flymeShutterIsTappedBecauseItsClickActionOnlyWorksEveryOtherTime() {
        assertTrue(needsTouchForShutter("com.flyme.bxcamera"))
        assertFalse(needsTouchForShutter("com.oplus.camera"))
    }

    @Test
    fun recognisesShutterNodes() {
        assertTrue(isShutterNode("com.oplus.camera:id/shutter_button", null, null))
        assertTrue(isShutterNode(null, null, "Shutter"))
        assertTrue(isShutterNode(null, null, "Ambil foto"))
        assertTrue(isShutterNode(null, "Take photo", null))
    }

    @Test
    fun ignoresOtherControls() {
        assertFalse(isShutterNode(null, null, "Switch camera"))
        assertFalse(isShutterNode(null, null, "Gallery"))
        assertFalse(isShutterNode("com.oplus.camera:id/shutter_speed", null, "Shutter speed"))
        assertFalse(isShutterNode(null, null, null))
    }

    @Test
    fun shutterIsAnsweredWithTheResultOfThePress() {
        val shutter = ControlMessage.Shutter("a1")
        assertEquals(ControlMessage.ShotOk("a1"), controlReply(shutter) { null })
        assertEquals(ControlMessage.ShotFailed("a1", "camera_not_foreground"), controlReply(shutter) { "camera_not_foreground" })
    }

    @Test
    fun pingIsAnsweredWithoutPressingAnything() {
        assertEquals(ControlMessage.Pong(5L), controlReply(ControlMessage.Ping(5L)) { error("tidak boleh menekan") })
        assertNull(controlReply(ControlMessage.ShotOk("a1")) { error("tidak boleh menekan") })
    }
}
