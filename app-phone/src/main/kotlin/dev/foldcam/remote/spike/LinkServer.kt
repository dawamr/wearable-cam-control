package dev.foldcam.remote.spike

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.isValidHello
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.thread

class Connection(
    val input: InputStream,
    val output: OutputStream,
    private val closer: () -> Unit,
) : Closeable {
    override fun close() {
        runCatching { closer() }
    }
}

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
                val connection =
                    try {
                        accept()
                    } catch (_: IOException) {
                        break
                    } catch (_: InterruptedException) {
                        break
                    }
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

    private fun handle(connection: Connection) {
        try {
            val hello = ControlCodec.readLine(connection.input)?.let(ControlCodec::decode)
            if (!isValidHello(hello, token)) return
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
