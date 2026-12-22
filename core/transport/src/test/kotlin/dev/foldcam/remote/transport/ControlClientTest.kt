package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.LineSigner
import dev.foldcam.remote.protocol.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class ControlClientTest {
    private val key = ByteArray(32) { 1 }
    private val phone = LineSigner(key, Side.PHONE)

    private fun client(
        incoming: String,
        output: ByteArrayOutputStream = ByteArrayOutputStream(),
    ) = ControlClient(Connection(ByteArrayInputStream(incoming.toByteArray()), output) {}, LineSigner(key, Side.WATCH))

    @Test
    fun sendsSignedLinesAndReadsUntilTheStreamEnds() {
        val incoming = phone.sign(ControlMessage.Status(5)) + "\n" + phone.sign(ControlMessage.CommandOk("a")) + "\n"
        val output = ByteArrayOutputStream()
        val client = client(incoming, output)
        val received = mutableListOf<ControlMessage>()

        client.send(ControlMessage.Shutter("a"))
        client.readLoop(received::add)

        assertEquals(ControlMessage.Shutter("a"), LineSigner(key, Side.PHONE).verify(output.toString().trim()))
        assertEquals(listOf(ControlMessage.Status(5), ControlMessage.CommandOk("a")), received)
    }

    @Test
    fun anUnsignedLineEndsTheConnection() {
        val client = client("{\"type\":\"shot_ok\",\"id\":\"a\"}\n")

        assertThrows(IOException::class.java) { client.readLoop {} }
    }
}
