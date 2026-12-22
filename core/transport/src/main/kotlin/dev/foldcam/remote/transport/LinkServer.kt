package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.Channel
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Menerima koneksi (TCP atau RFCOMM) lewat [accept]. Klien yang lulus jabat tangan untuk [channel]
 * menggantikan klien sebelumnya; [serve] berjalan di thread klien dan koneksi ditutup begitu ia kembali.
 */
class LinkServer(
    private val accept: () -> Connection,
    private val keyFor: (watchId: String) -> ByteArray?,
    private val channel: Channel,
    private val serve: (Connection, sessionKey: ByteArray) -> Unit,
) {
    private val lock = Any()
    private var current: Connection? = null

    @Volatile
    private var stopped = false

    fun start() {
        thread(name = "foldcam-accept", isDaemon = true) {
            while (!stopped) {
                val connection = acceptOrNull() ?: break
                // Jabat tangan berjalan di thread klien supaya klien yang diam tidak menahan accept.
                thread(name = "foldcam-client", isDaemon = true) { handle(connection) }
            }
        }
    }

    /** Pemanggil juga menutup server socket agar accept yang menunggu berhenti. */
    fun stop() {
        synchronized(lock) {
            stopped = true
            current?.close()
            current = null
        }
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
            val accepted = Handshake.server(connection, channel, keyFor) ?: return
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
