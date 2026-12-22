package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.PROTOCOL_VERSION
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class LinkServerTest {
    private class Client(
        token: String,
    ) {
        val closed = CountDownLatch(1)
        val authenticated = CountDownLatch(1)
        val connection =
            Connection(
                ByteArrayInputStream((ControlCodec.encode(ControlMessage.Hello(PROTOCOL_VERSION, token)) + "\n").toByteArray()),
                ByteArrayOutputStream(),
                { authenticated.countDown() },
            ) { closed.countDown() }

        fun wasClosed() = closed.await(2, TimeUnit.SECONDS)
    }

    private val incoming = LinkedBlockingQueue<Connection>()
    private val served = LinkedBlockingQueue<Connection>()
    private val clients = mutableListOf<Client>()

    // serve memblokir sampai koneksinya ditutup, seperti sink video.
    private val server =
        LinkServer({ incoming.take() }, "secret") { connection ->
            served.put(connection)
            clients.first { it.connection === connection }.closed.await(5, TimeUnit.SECONDS)
        }

    private fun connect(token: String) =
        Client(token).also {
            clients += it
            incoming.put(it.connection)
        }

    @After
    fun tearDown() = server.stop()

    @Test
    fun clientWithWrongTokenIsClosedAndNeverServed() {
        server.start()
        val client = connect("wrong")

        assertTrue(client.wasClosed())
        assertNull(served.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun newValidClientReplacesTheOneBeingServed() {
        server.start()
        val first = connect("secret")
        assertSame(first.connection, served.poll(2, TimeUnit.SECONDS))

        val second = connect("secret")

        assertTrue(first.wasClosed())
        assertSame(second.connection, served.poll(2, TimeUnit.SECONDS))
    }

    // Batas waktu baca untuk hello harus dicabut sebelum kanal dipakai terus-menerus.
    @Test
    fun onlyAValidClientIsToldItWasAccepted() {
        server.start()
        val bad = connect("wrong")
        assertTrue(bad.wasClosed())
        val good = connect("secret")

        assertTrue(good.authenticated.await(2, TimeUnit.SECONDS))
        assertEquals(1, bad.authenticated.count)
    }
}
