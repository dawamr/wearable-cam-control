package dev.wearcam.remote.transport

import dev.wearcam.remote.protocol.Channel
import java.io.IOException
import kotlin.concurrent.thread

internal const val MAX_PENDING = 4
private const val HANDSHAKE_TIMEOUT_MS = 5_000L

/**
 * Menerima koneksi (TCP atau RFCOMM) lewat [accept]. Klien yang lulus jabat tangan untuk [channel]
 * menggantikan klien sebelumnya; [serve] berjalan di thread klien dan koneksi ditutup begitu ia kembali.
 * Yang belum membuktikan diri dibatasi waktunya ([handshakeTimeoutMs]) dan jumlahnya ([MAX_PENDING]).
 */
class LinkServer(
    private val accept: () -> Connection,
    private val keyFor: (watchId: String) -> ByteArray?,
    private val channel: Channel,
    private val handshakeTimeoutMs: Long = HANDSHAKE_TIMEOUT_MS,
    private val serve: (Connection, sessionKey: ByteArray) -> Unit,
) {
    private val lock = Any()
    private var current: Connection? = null
    private val pending = ArrayDeque<Connection>()

    @Volatile
    private var stopped = false

    fun start() {
        thread(name = "wearcam-accept", isDaemon = true) {
            while (!stopped) {
                val connection = acceptOrNull() ?: break
                admit(connection)
                // Jabat tangan berjalan di thread klien supaya klien yang diam tidak menahan accept.
                thread(name = "wearcam-client", isDaemon = true) { handle(connection) }
            }
        }
    }

    /** Pemanggil juga menutup server socket agar accept yang menunggu berhenti. */
    fun stop() {
        synchronized(lock) {
            stopped = true
            current?.close()
            current = null
            pending.forEach { it.close() }
            pending.clear()
        }
    }

    // Yang tertua yang dikorbankan: jam yang sah selesai berjabat tangan jauh sebelum giliran itu tiba.
    private fun admit(connection: Connection) {
        synchronized(lock) {
            pending.addLast(connection)
            if (pending.size > MAX_PENDING) pending.removeFirst().close()
        }
    }

    private fun prove(connection: Connection) =
        try {
            connection.withDeadline(handshakeTimeoutMs) { Handshake.server(connection, channel, keyFor) }
        } finally {
            synchronized(lock) { pending.remove(connection) }
        }

    /** null berarti server socket ditutup atau thread dihentikan. */
    private fun acceptOrNull(): Connection? =
        try {
            accept()
        } catch (_: IOException) {
            null
        } catch (_: InterruptedException) {
            null
        }

    private fun handle(connection: Connection) {
        try {
            val accepted = prove(connection) ?: return
            connection.onAuthenticated()
            synchronized(lock) {
                if (stopped) return
                current?.close()
                current = connection
            }
            serve(connection, accepted.sessionKey)
        } catch (_: IOException) {
            // Klien terputus.
        } catch (_: RuntimeException) {
            // Kegagalan satu klien (misalnya encoder) tidak boleh menjatuhkan service.
        } catch (_: InterruptedException) {
            // Service berhenti.
        } finally {
            connection.close()
        }
    }
}
