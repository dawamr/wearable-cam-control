package dev.foldcam.remote.session

import dev.foldcam.remote.transport.Connection
import dev.foldcam.remote.transport.PairedWatch
import dev.foldcam.remote.transport.PairingClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class PairingListenerTest {
    private val key = ByteArray(32) { 3 }
    private val closed = pipedPair().second
    private val incoming = LinkedBlockingQueue<Connection>()
    private val events = LinkedBlockingQueue<Any>()
    private val listener =
        PairingListener(
            accept = { incoming.take().also { if (it === closed) throw IOException() } },
            closeServer = { incoming.put(closed) },
            code = "123456",
            phoneName = "Meizu",
            events =
                object : PairingEvents {
                    override fun found(watchName: String) = events.put("found $watchName")

                    override fun paired(watch: PairedWatch) = events.put(watch)

                    override fun lost() = events.put("lost")
                },
            newKey = { key },
        ).also { it.start() }

    @After
    fun stop() = listener.close()

    private fun next(): Any? = events.poll(2, TimeUnit.SECONDS)

    private fun dial(name: String): PairingClient {
        val (watch, phone) = pipedPair()
        incoming.put(phone)
        return PairingClient(watch, "w1", name).also { assertEquals("123456", it.request().code) }
    }

    @Test(timeout = 10_000)
    fun pairsOnlyAfterThePhoneUserAndTheWatchConfirm() {
        val client = dial("Galaxy Watch7")
        assertEquals("found Galaxy Watch7", next())

        listener.confirm()
        assertNull("jam belum menekan Cocok", events.poll(200, TimeUnit.MILLISECONDS))

        assertArrayEquals(key, client.confirm())
        assertEquals("w1", (next() as PairedWatch).id)
    }

    @Test(timeout = 10_000)
    fun aWatchThatConfirmsFirstStillWaitsForThePhone() {
        val client = dial("Jam")
        next()
        var stored: ByteArray? = null
        val watch = thread { stored = client.confirm() }

        watch.join(200)
        assertNull("HP belum menekan Pasangkan", stored)
        listener.confirm()

        watch.join(2_000)
        assertArrayEquals(key, stored)
    }

    @Test(timeout = 10_000)
    fun anAbandonedRequestIsReportedLost() {
        val client = dial("Jam")
        next()

        client.close()
        listener.confirm()

        assertEquals("lost", next())
    }

    @Test(timeout = 10_000)
    fun aNewRequestReplacesTheWaitingOne() {
        val old = dial("Lama")
        assertEquals("found Lama", next())
        val fresh = dial("Baru")
        assertEquals("found Baru", next())

        assertThrows(IOException::class.java) { old.confirm() }
        listener.confirm()

        assertArrayEquals(key, fresh.confirm())
        assertEquals("Baru", (next() as PairedWatch).name)
    }

    @Test(timeout = 10_000)
    fun closingEndsAPendingRequest() {
        val client = dial("Jam")
        next()

        listener.close()

        assertThrows(IOException::class.java) { client.confirm() }
        assertNull(events.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun codesHaveSixDigits() {
        repeat(200) { assertEquals(true, pairingCode().matches(Regex("\\d{6}"))) }
    }
}
