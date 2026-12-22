package dev.foldcam.remote.transport

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.LineSigner
import dev.foldcam.remote.protocol.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

private val sessionKey = ByteArray(32) { 3 }

private fun scripted(incoming: String = "") = Connection(ByteArrayInputStream(incoming.toByteArray()), ByteArrayOutputStream()) {}

private fun phone(address: String) = PhoneId(address, "HP $address", "w1", ByteArray(32))

private fun offering(address: String): Pair<String, () -> Connection> {
    val offer = ControlMessage.PairOffer("123456", "a2V5", "HP $address")
    return address to { scripted(ControlCodec.encode(offer) + "\n") }
}

private class FakeRegistry(
    vararg phones: PhoneId,
) : PhoneRegistry {
    val phones = phones.toMutableList()
    var used: String? = null

    override fun watchId() = "w1"

    override fun all() = phones.toList()

    override fun save(phone: PhoneId) {
        phones += phone
    }

    override fun forget(address: String) {
        phones.removeAll { it.address == address }
    }

    override fun lastAddress() = used

    override fun setLast(address: String) {
        used = address
    }
}

/** HP menjawab lewat Bluetooth kecuali alamatnya ada di [failures]. */
private class Phones(
    private val failures: Map<String, IOException> = emptyMap(),
    private val host: String? = null,
    private val wifiWorks: Boolean = false,
) : Connectors {
    val tried = mutableListOf<String>()

    override fun bluetoothControl(phone: PhoneId): Secured {
        tried += phone.address
        failures[phone.address]?.let { throw it }
        val welcome = LineSigner(sessionKey, Side.PHONE).sign(ControlMessage.Welcome(host))
        return Secured(scripted(welcome + "\n"), sessionKey)
    }

    override fun bluetoothVideo(phone: PhoneId) = Secured(scripted(), sessionKey)

    override fun tcpVideo(
        phone: PhoneId,
        host: String,
    ) = if (wifiWorks) Secured(scripted(), sessionKey) else throw IOException("tcp")

    override fun tcpControl(
        phone: PhoneId,
        host: String,
    ) = Secured(scripted(), sessionKey)
}

class PhoneSelectorTest {
    private fun selector(
        connectors: Connectors,
        registry: PhoneRegistry,
        vararg candidates: Pair<String, () -> Connection>,
    ) = PhoneSelector(connectors, registry, "Jam") { candidates.toList() }

    private fun connected(opened: Opened) = (opened as Opened.Connected).phone.address

    @Test
    fun offerComesBeforeAnotherPhonesSession() {
        val phones = Phones()
        val selector = selector(phones, FakeRegistry(phone("A")), offering("B"))

        val opened = selector.open(lookForPairing = true) as Opened.Offer

        assertEquals("B", opened.address)
        assertEquals("123456", opened.offer.code)
        assertTrue(phones.tried.isEmpty())
    }

    @Test
    fun pairingIsNotSearchedForWithoutBeingAsked() {
        val selector = selector(Phones(), FakeRegistry(phone("A")), offering("B"))

        assertEquals("A", connected(selector.open(lookForPairing = false)))
    }

    @Test
    fun anEmptyRegistryLooksForPairingByItself() {
        val selector = selector(Phones(), FakeRegistry(), offering("B"))

        assertTrue(selector.open(lookForPairing = false) is Opened.Offer)
    }

    @Test
    fun lastUsedPhoneIsTriedFirst() {
        val phones = Phones()
        val registry = FakeRegistry(phone("A"), phone("B")).apply { used = "B" }

        val opened = selector(phones, registry).open(lookForPairing = false)

        assertEquals("B", connected(opened))
        assertEquals(listOf("B"), phones.tried)
    }

    @Test
    fun theNextPhoneIsTriedAndRemembered() {
        val registry = FakeRegistry(phone("A"), phone("B"))

        val opened = selector(Phones(mapOf("A" to IOException("jauh"))), registry).open(lookForPairing = false)

        assertEquals("B", connected(opened))
        assertEquals("B", registry.used)
    }

    @Test
    fun unpairedPhoneIsForgotten() {
        val registry = FakeRegistry(phone("A"), phone("B"))

        val opened = selector(Phones(mapOf("A" to UnpairedException())), registry).open(lookForPairing = false)

        assertEquals("B", connected(opened))
        assertEquals(listOf("B"), registry.phones.map { it.address })
    }

    @Test
    fun forgettingTheOnlyPhoneEndsAsNotPaired() {
        val selector = selector(Phones(mapOf("A" to UnpairedException())), FakeRegistry(phone("A")))

        assertEquals(Opened.NotPaired, selector.open(lookForPairing = false))
    }

    @Test
    fun noPhonesAndNoOfferIsNotPaired() {
        val silent: Pair<String, () -> Connection> = "B" to { throw IOException("tidak membuka pairing") }

        assertEquals(Opened.NotPaired, selector(Phones(), FakeRegistry(), silent).open(lookForPairing = true))
    }

    @Test
    fun aVersionMismatchIsReportedRatherThanALaterFailure() {
        val failures = mapOf("A" to VersionException(), "B" to IOException("jauh"))
        val selector = selector(Phones(failures), FakeRegistry(phone("A"), phone("B")))

        assertThrows(VersionException::class.java) { selector.open(lookForPairing = false) }
    }

    @Test
    fun aBluetoothSessionStillTellsTheWifiAddress() {
        val opened = selector(Phones(host = "10.0.0.2"), FakeRegistry(phone("A"))).open(false) as Opened.Connected

        assertEquals(TransportKind.BLUETOOTH, opened.link.transport)
        assertEquals("10.0.0.2", opened.host)
    }

    @Test
    fun upgradeReturnsWifiLinkOrNull() {
        val failing = selector(Phones(), FakeRegistry())
        val working = selector(Phones(wifiWorks = true), FakeRegistry())

        assertNull(failing.upgrade(phone("A"), "10.0.0.2"))
        assertEquals(TransportKind.WIFI, working.upgrade(phone("A"), "10.0.0.2")?.transport)
    }
}
