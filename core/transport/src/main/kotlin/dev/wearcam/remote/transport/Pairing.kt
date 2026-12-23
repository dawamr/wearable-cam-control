package dev.wearcam.remote.transport

import dev.wearcam.remote.protocol.ControlMessage
import java.io.Closeable
import java.io.IOException
import java.util.Base64

/** Jam yang sudah dipasangkan, disimpan di HP. */
class PairedWatch(
    val id: String,
    val name: String,
    val key: ByteArray,
)

/** Yang ditampilkan di jam supaya bisa dicocokkan dengan layar HP. */
data class PairingOffer(
    val code: String,
    val phoneName: String,
)

private inline fun <reified T : ControlMessage> Connection.expect(): T = receive() as? T ?: throw IOException("Pemasangan dibatalkan")

/** Sisi HP, di atas kanal pairing Bluetooth. */
class PairingHost(
    private val connection: Connection,
    private val code: String,
    private val phoneName: String,
    private val newKey: () -> ByteArray,
) {
    private var pending: PairedWatch? = null

    /** Memblokir sampai jam meminta, lalu mengirim kode. Mengembalikan nama jam. */
    fun awaitRequest(): String {
        val request = connection.expect<ControlMessage.PairRequest>()
        val watch = PairedWatch(request.watchId, request.watchName, newKey())
        val key = Base64.getEncoder().encodeToString(watch.key)
        connection.send(ControlMessage.PairOffer(code, key, phoneName))
        pending = watch
        return watch.name
    }

    /** Dipanggil sesudah pengguna menekan Pasangkan. Baru kembali bila jam juga sudah setuju. */
    fun confirm(): PairedWatch {
        val watch = checkNotNull(pending) { "awaitRequest belum berhasil" }
        connection.expect<ControlMessage.PairConfirm>()
        connection.send(ControlMessage.PairDone)
        return watch
    }
}

/** Sisi jam. */
class PairingClient(
    private val connection: Connection,
    private val watchId: String,
    private val watchName: String,
) : Closeable {
    private var key: ByteArray? = null

    fun request(): PairingOffer {
        connection.send(ControlMessage.PairRequest(watchId, watchName))
        val offer = connection.expect<ControlMessage.PairOffer>()
        key =
            try {
                Base64.getDecoder().decode(offer.key)
            } catch (e: IllegalArgumentException) {
                throw IOException("Kunci pairing tidak sah", e)
            }
        return PairingOffer(offer.code, offer.phoneName)
    }

    /** Kunci baru boleh disimpan sesudah HP menjawab selesai. */
    fun confirm(): ByteArray {
        val offered = checkNotNull(key) { "request belum berhasil" }
        connection.send(ControlMessage.PairConfirm)
        connection.expect<ControlMessage.PairDone>()
        return offered
    }

    override fun close() = connection.close()
}
