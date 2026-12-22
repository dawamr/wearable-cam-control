package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.transport.CommandLedger
import dev.foldcam.remote.transport.Connection
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ControlServerTest {
    private var presses = 0
    private val server = ControlServer({ "192.168.1.5" }, { 80 }, CommandLedger()) { null.also { presses++ } }

    private fun exchange(vararg messages: ControlMessage): List<ControlMessage> {
        val input = messages.joinToString("") { ControlCodec.encode(it) + "\n" }
        val output = ByteArrayOutputStream()
        server.serve(Connection(ByteArrayInputStream(input.toByteArray()), output) {})
        val lines = output.toString().trim().lines()
        return lines.mapNotNull(ControlCodec::decode)
    }

    @Test
    fun welcomeAndBatteryComeBeforeAnyReply() {
        assertEquals(
            listOf(ControlMessage.Welcome("192.168.1.5"), ControlMessage.Status(80), ControlMessage.Pong(7)),
            exchange(ControlMessage.Ping(7)),
        )
    }

    @Test
    fun repeatedShutterIdPressesOnce() {
        val replies = exchange(ControlMessage.Shutter("a"), ControlMessage.Shutter("a"))

        assertEquals(1, presses)
        assertEquals(listOf(ControlMessage.ShotOk("a"), ControlMessage.ShotOk("a")), replies.drop(2))
    }
}
