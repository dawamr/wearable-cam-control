package dev.foldcam.remote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class ControlMessageTest {
    @Test
    fun shutterWireFormat() {
        assertEquals("""{"type":"shutter","id":"a1"}""", ControlCodec.encode(ControlMessage.Shutter("a1")))
    }

    @Test
    fun protocolVersionIsFour() {
        assertEquals(4, PROTOCOL_VERSION)
    }

    @Test
    fun everyMessageSurvivesARoundTrip() {
        val messages =
            listOf(
                ControlMessage.Hello(PROTOCOL_VERSION, "watch-1", Channel.VIDEO, "nonce"),
                ControlMessage.Challenge("nonce", "proof"),
                ControlMessage.Proof("proof"),
                ControlMessage.Rejected(RejectReason.UNPAIRED),
                ControlMessage.Bye,
                ControlMessage.PairRequest("watch-1", "Galaxy Watch7"),
                ControlMessage.PairOffer("123456", "a2V5", "Meizu"),
                ControlMessage.PairConfirm,
                ControlMessage.PairDone,
                ControlMessage.Status(80, "192.168.1.2"),
                ControlMessage.Shutter("a1"),
                ControlMessage.Record("a", true),
                ControlMessage.SetMode("b", CameraMode.PORTRAIT),
                ControlMessage.SetLens("c", "0.5"),
                ControlMessage.CommandOk("a"),
                ControlMessage.CommandFailed("a", FailureReason.WRONG_MODE),
                ControlMessage.Camera(open = false),
                ControlMessage.Camera(
                    open = true,
                    mode = CameraMode.VIDEO,
                    modes = listOf(CameraMode.PHOTO, CameraMode.VIDEO, CameraMode.PORTRAIT),
                    lenses = listOf("0.5", "1", "2"),
                    lens = "1",
                    recordingSeconds = 6,
                ),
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
