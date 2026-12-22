package dev.foldcam.remote.transport

import java.io.IOException

private const val OFFER_TIMEOUT_MS = 5_000L

/** Simpanan HP yang sudah dipasangkan di sisi jam. */
interface PhoneRegistry {
    /** Id tetap jam ini. */
    fun watchId(): String

    fun all(): List<PhoneId>

    fun save(phone: PhoneId)

    fun forget(address: String)

    fun lastAddress(): String?

    fun setLast(address: String)
}

sealed interface Opened {
    class Connected(
        val phone: PhoneId,
        val link: Link,
        val host: String?,
    ) : Opened

    /** Sebuah HP sedang menunggu dipasangkan; [client] masih terbuka. */
    class Offer(
        val address: String,
        val client: PairingClient,
        val offer: PairingOffer,
    ) : Opened

    data object NotPaired : Opened
}

/** Memilih apa yang dibuka jam: tawaran pemasangan, atau sesi dengan salah satu HP yang dikenal. */
class PhoneSelector(
    private val connectors: Connectors,
    private val registry: PhoneRegistry,
    private val watchName: String,
    private val pairingCandidates: () -> List<Pair<String, () -> Connection>>,
) {
    private val links = LinkSelector(connectors)

    /** Memblokir. Melempar IOException bila ada HP terpasang tetapi tidak satu pun menjawab. */
    fun open(lookForPairing: Boolean): Opened {
        val search = lookForPairing || registry.all().isEmpty()
        return (if (search) findOffer() else null) ?: connect()
    }

    /** Jalur Wi-Fi ke HP yang sedang dipakai lewat Bluetooth, atau null bila belum bisa. */
    fun upgrade(
        phone: PhoneId,
        host: String,
    ): Link? = links.openWifi(phone, host)

    private fun findOffer(): Opened.Offer? = pairingCandidates().firstNotNullOfOrNull { offerFrom(it.first, it.second) }

    // HP yang tidak sedang memasangkan menolak sambungan, jadi kegagalan di sini biasa.
    private fun offerFrom(
        address: String,
        connect: () -> Connection,
    ): Opened.Offer? =
        try {
            val connection = connect()
            val client = PairingClient(connection, registry.watchId(), watchName)
            var offered = false
            try {
                val offer = connection.withDeadline(OFFER_TIMEOUT_MS) { client.request() }
                offered = true
                Opened.Offer(address, client, offer)
            } finally {
                if (!offered) client.close()
            }
        } catch (_: IOException) {
            null
        }

    private fun connect(): Opened {
        val last = registry.lastAddress()
        var failure: IOException? = null
        for (phone in registry.all().sortedBy { it.address != last }) {
            try {
                val link = links.open(phone)
                registry.setLast(phone.address)
                return Opened.Connected(phone, link, link.host)
            } catch (_: UnpairedException) {
                registry.forget(phone.address)
            } catch (e: IOException) {
                // Beda versi lebih berguna bagi pengguna daripada HP lain yang sekadar jauh.
                if (failure !is VersionException) failure = e
            }
        }
        if (registry.all().isEmpty()) return Opened.NotPaired
        throw failure ?: IOException("HP tidak bisa dihubungi")
    }
}
