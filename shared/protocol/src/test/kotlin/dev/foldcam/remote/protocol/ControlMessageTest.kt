package dev.foldcam.remote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class ControlMessageTest {
    @Test
    fun shutterWireFormat() {
        assertEquals("""{"type":"shutter","id":"a1"}""", ControlCodec.encode(ControlMessage.Shutter("a1")))
    }

    @Test
    fun everyMessageSurvivesARoundTrip() {
        val messages =
            listOf(
                ControlMessage.Hello(PROTOCOL_VERSION, "token"),
                ControlMessage.Shutter("a1"),
                ControlMessage.ShotOk("a1"),
                ControlMessage.ShotFailed("a1", "camera_not_foreground"),
                ControlMessage.Ping(10L),
                ControlMessage.Pong(10L),
            )
        for (message in messages) {
            val line = ControlCodec.encode(message)
            assertFalse(line.contains('\n'))
            assertEquals(message, ControlCodec.decode(line))
        }
    }

    @Test
    fun garbageAndUnknownTypesDecodeToNull() {
        assertNull(ControlCodec.decode("bukan json"))
        assertNull(ControlCodec.decode("""{"type":"zoom"}"""))
        assertNull(ControlCodec.decode("""{"type":"shutter"}"""))
    }

    @Test
    fun helloIsValidOnlyWithMatchingVersionAndToken() {
        assertTrue(isValidHello(ControlMessage.Hello(2, "secret"), "secret"))
        assertFalse(isValidHello(ControlMessage.Hello(2, "other"), "secret"))
        assertFalse(isValidHello(ControlMessage.Hello(3, "secret"), "secret"))
        assertFalse(isValidHello(ControlMessage.Shutter("secret"), "secret"))
        assertFalse(isValidHello(null, "secret"))
        assertFalse(isValidHello(ControlMessage.Hello(2, ""), ""))
    }

    @Test
    fun helloOfVersionOneIsRejected() {
        assertFalse(isValidHello(ControlMessage.Hello(1, "secret"), "secret"))
    }

    @Test
    fun welcomeAndStatusRoundTrip() {
        val messages =
            listOf(
                ControlMessage.Welcome("192.168.1.2"),
                ControlMessage.Welcome(null),
                ControlMessage.Status(batteryPercent = 80),
            )
        for (message in messages) {
            assertEquals(message, ControlCodec.decode(ControlCodec.encode(message)))
        }
    }

    @Test
    fun readLineStopsAtNewline() {
        val input = ByteArrayInputStream("a\nXYZ".toByteArray())

        assertEquals("a", ControlCodec.readLine(input))
        assertEquals("XYZ", input.readBytes().decodeToString())
    }

    @Test
    fun readLineReturnsNullAtEndOfStream() {
        assertNull(ControlCodec.readLine(ByteArrayInputStream(ByteArray(0))))
        assertNull(ControlCodec.readLine(ByteArrayInputStream("terpotong".toByteArray())))
    }

    @Test
    fun readLineRejectsOverlongLines() {
        val input = ByteArrayInputStream(ByteArray(5000) { 'x'.code.toByte() })

        assertThrows(IOException::class.java) { ControlCodec.readLine(input) }
    }
}
