package dev.foldcam.remote.session

import dev.foldcam.remote.transport.Connection
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue

/**
 * Satu arah byte di memori. Tidak memakai PipedInputStream, yang menganggap pipa rusak bila thread
 * penulis terakhir sudah selesai; socket sungguhan tidak begitu.
 */
private class Pipe {
    private val bytes = LinkedBlockingQueue<Int>()

    @Volatile
    private var closed = false

    val input =
        object : InputStream() {
            override fun read(): Int = bytes.take().also { if (it < 0) bytes.put(it) }
        }

    val output =
        object : OutputStream() {
            override fun write(b: Int) {
                if (closed) throw IOException("Pipa ditutup")
                bytes.put(b and 0xff)
            }

            override fun close() {
                closed = true
                bytes.put(-1)
            }
        }
}

/** Dua ujung sambungan di memori: (jam, HP). Menutup satu ujung mengakhiri bacaan di kedua sisi. */
internal fun pipedPair(): Pair<Connection, Connection> {
    val toPhone = Pipe()
    val toWatch = Pipe()

    fun close() {
        toPhone.output.close()
        toWatch.output.close()
    }
    val phone = Connection(toPhone.input, toWatch.output) { close() }
    val watch = Connection(toWatch.input, toPhone.output) { close() }
    return watch to phone
}
