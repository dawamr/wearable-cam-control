package dev.wearcam.remote.protocol

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

const val PROTOCOL_VERSION = 5

data class FrameHeader(
    val sequence: Int,
    val captureTimestampUs: Long,
    val isKeyframe: Boolean,
    val payloadLength: Int,
)

/**
 * Header 17 byte, big-endian: nomor urut(4), timestamp capture(8), flag(1, bit0 = keyframe), panjang payload(4).
 * Di jaringan frame selalu lewat [FrameCipher], jadi baca dan tulis polosnya tidak keluar dari modul ini.
 */
object FrameCodec {
    const val HEADER_SIZE = 17
    const val MAX_PAYLOAD = 1_048_576

    private const val FLAG_KEYFRAME = 1

    internal fun header(header: FrameHeader): ByteArray =
        ByteBuffer
            .allocate(HEADER_SIZE)
            .putInt(header.sequence)
            .putLong(header.captureTimestampUs)
            .put((if (header.isKeyframe) FLAG_KEYFRAME else 0).toByte())
            .putInt(header.payloadLength)
            .array()

    internal fun write(
        out: OutputStream,
        header: FrameHeader,
        payload: ByteArray,
    ) {
        out.write(header(header))
        out.write(payload, 0, header.payloadLength)
        out.flush()
    }

    /** Membaca satu frame ke [buffer]. Mengembalikan null hanya bila stream berakhir tepat di batas frame. */
    internal fun read(
        input: InputStream,
        buffer: ByteArray,
    ): FrameHeader? {
        val bytes = ByteArray(HEADER_SIZE)
        val first = input.read(bytes, 0, HEADER_SIZE)
        if (first < 0) return null
        input.readFully(bytes, first, HEADER_SIZE - first)

        val data = ByteBuffer.wrap(bytes)
        val sequence = data.int
        val timestamp = data.long
        val flags = data.get().toInt()
        val length = data.int
        if (length < 0 || length > buffer.size) throw IOException("Panjang payload tidak valid: $length")

        input.readFully(buffer, 0, length)
        return FrameHeader(sequence, timestamp, flags and FLAG_KEYFRAME != 0, length)
    }

    private fun InputStream.readFully(
        target: ByteArray,
        offset: Int,
        length: Int,
    ) {
        var done = 0
        while (done < length) {
            val count = read(target, offset + done, length - done)
            if (count < 0) throw EOFException("Stream terpotong di tengah frame")
            done += count
        }
    }
}
