package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.Auth
import dev.foldcam.remote.protocol.Channel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class LinkServerTest {
    private class Client(
        key: ByteArray,
    ) {
        val closed = CountDownLatch(1)
        val authenticated = CountDownLatch(1)
        private val toPhone = PipedOutputStream()
        private val toWatch = PipedOutputStream()
        val connection =
            Connection(PipedInputStream(toPhone, 8192), toWatch, { authenticated.countDown() }) {
                toWatch.close()
                closed.countDown()
            }

        init {
            val watch = Connection(PipedInputStream(toWatch, 8192), toPhone) { toPhone.close() }
            thread(isDaemon = true) {
                // Jam yang tidak percaya pada HP menutup sambungannya, seperti di perangkat.
                runCatching { Handshake.client(watch, "w1", Channel.CONTROL, key) }.onFailure { watch.close() }
                // Pipa dianggap putus bila thread penulisnya mati, jadi thread ini dibiarkan hidup.
                closed.await(10, TimeUnit.SECONDS)
            }
        }

        fun wasClosed() = closed.await(2, TimeUnit.SECONDS)
    }

    private val secret = Auth.newKey()
    private val incoming = LinkedBlockingQueue<Connection>()
    private val served = LinkedBlockingQueue<Connection>()
    private val clients = mutableListOf<Client>()

    // serve memblokir sampai koneksinya ditutup, seperti sink video.
    private val server =
        LinkServer({ incoming.take() }, { secret }, Channel.CONTROL) { connection, _ ->
            served.put(connection)
            clients.first { it.connection === connection }.closed.await(5, TimeUnit.SECONDS)
        }

    private fun connect(key: ByteArray) =
        Client(key).also {
            clients += it
            incoming.put(it.connection)
        }

    @After
    fun tearDown() = server.stop()

    @Test
    fun clientWithTheWrongKeyIsClosedAndNeverServed() {
        server.start()
        val client = connect(Auth.newKey())

        assertTrue(client.wasClosed())
        assertNull(served.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun newValidClientReplacesTheOneBeingServed() {
        server.start()
        val first = connect(secret)
        assertSame(first.connection, served.poll(2, TimeUnit.SECONDS))

        val second = connect(secret)

        assertTrue(first.wasClosed())
        assertSame(second.connection, served.poll(2, TimeUnit.SECONDS))
    }

    // Batas waktu baca untuk hello harus dicabut sebelum kanal dipakai terus-menerus.
    @Test
    fun onlyAValidClientIsToldItWasAccepted() {
        server.start()
        val bad = connect(Auth.newKey())
        assertTrue(bad.wasClosed())
        val good = connect(secret)

        assertTrue(good.authenticated.await(2, TimeUnit.SECONDS))
        assertEquals(1, bad.authenticated.count)
    }
}
