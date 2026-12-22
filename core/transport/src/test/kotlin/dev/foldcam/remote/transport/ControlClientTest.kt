package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.ControlMessage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ControlClientTest {
    @Test
    fun sendsOneLinePerMessageAndReadsUntilTheStreamEnds() {
        val incoming = "{\"type\":\"status\",\"batteryPercent\":5}\nsampah\n{\"type\":\"shot_ok\",\"id\":\"a\"}\n"
        val output = ByteArrayOutputStream()
        val client = ControlClient(Connection(ByteArrayInputStream(incoming.toByteArray()), output) {})
        val received = mutableListOf<ControlMessage>()

        client.send(ControlMessage.Shutter("a"))
        client.readLoop(received::add)

        assertEquals("{\"type\":\"shutter\",\"id\":\"a\"}\n", output.toString())
        assertEquals(listOf(ControlMessage.Status(5), ControlMessage.ShotOk("a")), received)
    }
}
