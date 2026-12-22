package dev.foldcam.remote.wear.session

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.transport.Connection
import dev.foldcam.remote.transport.Opened
import dev.foldcam.remote.transport.PairingClient
import dev.foldcam.remote.transport.PhoneId
import dev.foldcam.remote.transport.PhoneRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Base64

class WatchOpenedTest {
    private val saved = mutableListOf<PhoneId>()
    private var last: String? = null
    private val registry =
        object : PhoneRegistry {
            override fun watchId() = "w1"

            override fun all() = saved

            override fun save(phone: PhoneId) {
                saved += phone
            }

            override fun forget(address: String) = Unit

            override fun lastAddress() = last

            override fun setLast(address: String) {
                last = address
            }
        }
    private var closed = false
    private val key = ByteArray(32) { 4 }

    /** Tawaran dari HP yang sudah mengirim [replies]. */
    private fun offer(vararg replies: ControlMessage): WatchOpened.Offer {
        val input = replies.joinToString("") { ControlCodec.encode(it) + "\n" }
        val connection = Connection(ByteArrayInputStream(input.toByteArray()), ByteArrayOutputStream()) { closed = true }
        val client = PairingClient(connection, "w1", "Jam")
        return Opened.Offer("AA", client, client.request()).toWatch(registry) as WatchOpened.Offer
    }

    private val pairOffer = ControlMessage.PairOffer("123456", Base64.getEncoder().encodeToString(key), "Meizu")

    @Test
    fun confirmStoresThePhoneAsLastUsed() {
        val offer = offer(pairOffer, ControlMessage.PairDone)
        assertEquals("123456", offer.code)
        assertTrue(saved.isEmpty())

        offer.confirm()

        val phone = saved.single()
        assertEquals(listOf("AA", "Meizu", "w1"), listOf(phone.address, phone.name, phone.watchId))
        assertArrayEquals(key, phone.key)
        assertEquals("AA", last)
        assertTrue(closed)
    }

    @Test
    fun nothingIsStoredWhenThePhoneNeverFinishes() {
        val offer = offer(pairOffer)

        assertThrows(IOException::class.java) { offer.confirm() }

        assertTrue(saved.isEmpty())
    }

    @Test
    fun theOfferSaysWhetherAPhoneIsAlreadyPaired() {
        assertEquals(false, offer(pairOffer).hasPhone)

        saved += PhoneId("BB", "Find N3", "w1", key)

        assertEquals(true, offer(pairOffer).hasPhone)
    }
}
