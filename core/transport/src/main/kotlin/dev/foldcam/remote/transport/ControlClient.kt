package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import java.io.Closeable

/** Pesan kontrol di atas satu [Connection]; dipakai di kedua sisi. */
class ControlClient(
    private val connection: Connection,
) : Closeable {
    /** Aman dipanggil dari beberapa thread. Melempar IOException bila sambungan putus. */
    @Synchronized
    fun send(message: ControlMessage) {
        connection.output.write((ControlCodec.encode(message) + "\n").toByteArray())
        connection.output.flush()
    }

    /**
     * Memblokir sampai aliran berakhir (kembali) atau gagal (IOException).
     * Baris yang tidak dikenal dilewati.
     */
    fun readLoop(onMessage: (ControlMessage) -> Unit) {
        while (true) {
            val line = ControlCodec.readLine(connection.input) ?: return
            ControlCodec.decode(line)?.let(onMessage)
        }
    }

    override fun close() = connection.close()
}
