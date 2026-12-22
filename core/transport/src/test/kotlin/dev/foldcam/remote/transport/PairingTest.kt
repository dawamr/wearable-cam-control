package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.concurrent.thread

class PairingTest {
    private val key = ByteArray(32) { 7 }

    private fun host(connection: Connection) = PairingHost(connection, "123456", "Meizu") { key }

    @Test(timeout = 5_000)
    fun keyIsStoredOnlyAfterBothConfirm() {
        val (watch, phone) = pipedPair()
        var name: String? = null
        var stored: PairedWatch? = null
        val server =
            thread {
                val host = host(phone)
                name = host.awaitRequest()
                stored = host.confirm()
            }
        val client = PairingClient(watch, "w1", "Galaxy Watch7")

        val offer = client.request()
        server.join(200)

        assertEquals("123456" to "Meizu", offer.code to offer.phoneName)
        assertNull("HP menunggu konfirmasi jam", stored)
        assertArrayEquals(key, client.confirm())
        server.join(2_000)
        assertEquals("Galaxy Watch7", name)
        assertEquals("w1", stored?.id)
        assertArrayEquals(key, stored?.key)
    }

    @Test(timeout = 5_000)
    fun abandonedPairingReturnsNothing() {
        val (watch, phone) = pipedPair()
        var failure: Throwable? = null
        var stored: PairedWatch? = null
        val server =
            thread {
                val host = host(phone)
                host.awaitRequest()
                failure = runCatching { stored = host.confirm() }.exceptionOrNull()
            }
        val client = PairingClient(watch, "w1", "Jam")
        client.request()

        client.close()
        server.join(2_000)

        assertNull(stored)
        assertNotNull(failure as? IOException)
    }

    @Test(timeout = 5_000)
    fun theWatchGetsNoKeyWhenThePhoneGivesUp() {
        val (watch, phone) = pipedPair()
        val server =
            thread {
                host(phone).awaitRequest()
                phone.close()
            }
        val client = PairingClient(watch, "w1", "Jam")
        client.request()
        server.join(2_000)

        assertThrows(IOException::class.java) { client.confirm() }
        assertTrue(!server.isAlive)
    }

    @Test(timeout = 5_000)
    fun aMalformedKeyIsAnIoFailureNotACrash() {
        val offer = ControlCodec.encode(ControlMessage.PairOffer("123456", "bukan base64 !!", "HP")) + "\n"
        val connection = Connection(ByteArrayInputStream(offer.toByteArray()), ByteArrayOutputStream()) {}

        assertThrows(IOException::class.java) { PairingClient(connection, "w1", "Jam").request() }
    }
}
