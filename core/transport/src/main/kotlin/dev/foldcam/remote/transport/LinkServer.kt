package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.isValidHello
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Menerima koneksi (TCP atau RFCOMM) lewat [accept]. Klien dengan hello sah menggantikan klien
 * sebelumnya; [serve] berjalan di thread klien dan koneksi ditutup begitu ia kembali.
 */
class LinkServer(
    private val accept: () -> Connection,
    private val token: String,
    private val serve: (Connection) -> Unit,
) {
    private val lock = Any()
    private var current: Connection? = null

    @Volatile
    private var stopped = false

    fun start() {
        thread(name = "foldcam-accept", isDaemon = true) {
            while (!stopped) {
                val connection = acceptOrNull() ?: break
                // Hello dibaca di thread klien supaya klien yang diam tidak menahan accept.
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
            val hello = ControlCodec.readLine(connection.input)?.let(ControlCodec::decode)
            if (!isValidHello(hello, token)) return
            connection.onAuthenticated()
            synchronized(lock) {
                if (stopped) return
                current?.close()
                current = connection
            }
            serve(connection)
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
