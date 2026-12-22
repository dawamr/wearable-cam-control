package dev.foldcam.remote.transport

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream

private class Fake(
    lines: String = "",
) {
    var closed = false
    val connection = Connection(ByteArrayInputStream(lines.toByteArray()), ByteArrayOutputStream()) { closed = true }
}

private fun welcome(host: String?) = ControlCodec.encode(ControlMessage.Welcome(host)) + "\n"

private class FakeConnectors(
    host: String?,
    private val tcpVideoWorks: Boolean = true,
    private val tcpControlWorks: Boolean = true,
    private val bluetoothVideoWorks: Boolean = true,
) : Connectors {
    val control = Fake(welcome(host))
    val btVideo = Fake()
    val tcpVideo = Fake()
    val tcpControl = Fake()
    val hosts = mutableListOf<String>()

    override fun bluetoothControl() = control.connection

    override fun bluetoothVideo() = btVideo.connection.also { if (!bluetoothVideoWorks) throw IOException("bt video") }

    override fun tcpVideo(host: String): Connection {
        hosts += host
        if (!tcpVideoWorks) throw IOException("tcp video")
        return tcpVideo.connection
    }

    override fun tcpControl(host: String): Connection {
        if (!tcpControlWorks) throw IOException("tcp control")
        return tcpControl.connection
    }
}

class LinkSelectorTest {
    @Test
    fun selectorUsesWifiWhenTcpConnects() {
        val connectors = FakeConnectors(host = "10.0.0.2")

        val link = LinkSelector(connectors).open()

        assertEquals(TransportKind.WIFI, link.transport)
        assertSame(connectors.tcpVideo.connection, link.video)
        assertEquals(listOf("10.0.0.2"), connectors.hosts)
        // Kanal Bluetooth yang dibiarkan terbuka bisa membekukan preview Wi-Fi.
        assertTrue(connectors.control.closed)
        link.control.send(ControlMessage.Shutter("a"))
        val output = connectors.tcpControl.connection.output
        val sent = output.toString()
        assertTrue(sent.contains("shutter"))
    }

    @Test
    fun selectorFallsBackToBluetoothWhenTcpFails() {
        val connectors = FakeConnectors(host = "10.0.0.2", tcpVideoWorks = false)

        val link = LinkSelector(connectors).open()

        assertEquals(TransportKind.BLUETOOTH, link.transport)
        assertSame(connectors.btVideo.connection, link.video)
        assertTrue(!connectors.control.closed)
    }

    @Test
    fun selectorFallsBackWhenTcpControlFailsAndClosesTcpVideo() {
        val connectors = FakeConnectors(host = "10.0.0.2", tcpControlWorks = false)

        val link = LinkSelector(connectors).open()

        assertEquals(TransportKind.BLUETOOTH, link.transport)
        assertTrue(connectors.tcpVideo.closed)
    }

    @Test
    fun selectorFallsBackWhenHostIsNull() {
        val connectors = FakeConnectors(host = null)

        val link = LinkSelector(connectors).open()

        assertEquals(TransportKind.BLUETOOTH, link.transport)
        assertTrue(connectors.hosts.isEmpty())
    }

    @Test
    fun failedSelectionClosesWhatItOpened() {
        val connectors = FakeConnectors(host = null, bluetoothVideoWorks = false)

        assertThrows(IOException::class.java) { LinkSelector(connectors).open() }

        assertTrue(connectors.control.closed)
    }

    @Test
    fun missingWelcomeIsAnError() {
        val silent = Fake()
        val connectors =
            object : Connectors by FakeConnectors(host = null) {
                override fun bluetoothControl() = silent.connection
            }

        assertThrows(IOException::class.java) { LinkSelector(connectors).open() }
        assertTrue(silent.closed)
    }

    @Test(timeout = 5_000)
    fun welcomeThatNeverComesTimesOut() {
        val output = PipedOutputStream()
        val input = PipedInputStream(output)
        val silent = Connection(input, ByteArrayOutputStream()) { output.close() }
        val connectors =
            object : Connectors by FakeConnectors(host = null) {
                override fun bluetoothControl() = silent
            }

        assertThrows(IOException::class.java) { LinkSelector(connectors, welcomeTimeoutMs = 100).open() }
    }
}
