package dev.wearcam.remote.transport

import dev.wearcam.remote.protocol.ControlCodec
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.protocol.LineSigner
import java.io.Closeable

/** Pesan kontrol bertanda di atas satu [Connection] yang sudah lulus jabat tangan; dipakai di kedua sisi. */
class ControlClient(
    private val connection: Connection,
    private val signer: LineSigner,
) : Closeable {
    /** Aman dipanggil dari beberapa thread. Melempar IOException bila sambungan putus. */
    @Synchronized
    fun send(message: ControlMessage) {
        connection.output.write((signer.sign(message) + "\n").toByteArray())
        connection.output.flush()
    }

    /**
     * Memblokir sampai aliran berakhir (kembali) atau gagal (IOException).
     * Baris yang tidak sah juga IOException.
     */
    fun readLoop(onMessage: (ControlMessage) -> Unit) {
        while (true) {
            val line = ControlCodec.readLine(connection.input) ?: return
            onMessage(signer.verify(line))
        }
    }

    override fun close() = connection.close()
}
