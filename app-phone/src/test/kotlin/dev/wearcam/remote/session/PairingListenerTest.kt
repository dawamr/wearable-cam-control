package dev.wearcam.remote.session

import dev.wearcam.remote.transport.Connection
import dev.wearcam.remote.transport.PairedWatch
import dev.wearcam.remote.transport.PairingClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    private var codes = 0
    private val listener =
        PairingListener(
            accept = { incoming.take().also { if (it === closed) throw IOException() } },
            closeServer = { incoming.put(closed) },
            newCode = { "%06d".format(++codes) },
            phoneName = "Meizu",
            events =
                object : PairingEvents {
                    override fun found(
                        watchName: String,
                        code: String,
                    ) = events.put("found $watchName $code")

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
        return PairingClient(watch, "w1", name).also { shown = it.request().code }
    }

    /** Kode yang diterima jam dari [dial] terakhir. */
    private lateinit var shown: String

    @Test(timeout = 10_000)
    fun pairsOnlyAfterThePhoneUserAndTheWatchConfirm() {
        val client = dial("Galaxy Watch7")
        assertEquals("found Galaxy Watch7 $shown", next())

        listener.confirm(shown)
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
        listener.confirm(shown)

        watch.join(2_000)
        assertArrayEquals(key, stored)
    }

    @Test(timeout = 10_000)
    fun anAbandonedRequestIsReportedLost() {
        val client = dial("Jam")
        next()

        client.close()
        listener.confirm(shown)

        assertEquals("lost", next())
    }

    @Test(timeout = 10_000)
    fun aNewRequestReplacesTheWaitingOne() {
        val old = dial("Lama")
        assertEquals("found Lama $shown", next())
        val fresh = dial("Baru")
        assertEquals("found Baru $shown", next())

        assertThrows(IOException::class.java) { old.confirm() }
        listener.confirm(shown)

        assertArrayEquals(key, fresh.confirm())
        assertEquals("Baru", (next() as PairedWatch).name)
    }

    @Test(timeout = 10_000)
    fun confirmingAReplacedCodePairsNobody() {
        dial("Jam")
        val seen = shown
        next()
        val other = dial("Lain")
        next()
        var stored: ByteArray? = null
        val waiting = thread { stored = other.confirm() }

        listener.confirm(seen)
        waiting.join(200)
        assertNull("pengguna menyetujui kode jam yang pertama", stored)

        listener.confirm(shown)
        waiting.join(2_000)
        assertArrayEquals(key, stored)
    }

    @Test(timeout = 10_000)
    fun closingEndsAPendingRequest() {
        val client = dial("Jam")
        next()

        listener.close()

        assertThrows(IOException::class.java) { client.confirm() }
        assertNull(events.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test(timeout = 10_000)
    fun everyRequestGetsItsOwnCode() {
        val codes =
            List(2) {
                val (watch, phone) = pipedPair()
                incoming.put(phone)
                PairingClient(watch, "w1", "Jam").request().code
            }

        assertNotEquals(codes[0], codes[1])
    }

    @Test
    fun codesHaveSixDigits() {
        repeat(200) { assertEquals(true, pairingCode().matches(Regex("\\d{6}"))) }
    }
}
