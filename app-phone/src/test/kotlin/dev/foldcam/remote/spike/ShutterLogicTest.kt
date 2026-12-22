package dev.foldcam.remote.spike

import dev.foldcam.remote.protocol.ControlMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShutterLogicTest {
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
