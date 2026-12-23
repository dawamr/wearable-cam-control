package dev.wearcam.remote.protocol

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val TAG_BYTES = 16
private const val NONCE_BYTES = 12
private const val COUNTER_AT = NONCE_BYTES - Long.SIZE_BYTES
private const val SMALLEST_SCRATCH = 262_144

/**
 * Frame video satu sambungan, satu arah, dienkripsi AES-256-GCM dengan kunci turunan dari kunci sesi
 * sambungan itu. Nonce-nya nomor urut yang tidak dikirim, jadi frame yang diubah, diulang, disisipkan, atau
 * dilewati gagal dibuka. Header tetap terbaca (panjangnya dibutuhkan) tetapi ikut diautentikasi.
 *
 * Satu objek hanya untuk satu sambungan dan satu thread: nonce tidak boleh terulang.
 */
class FrameCipher(
    sessionKey: ByteArray,
) {
    private val key = SecretKeySpec(Auth.videoKey(sessionKey), "AES")
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private val nonce = ByteArray(NONCE_BYTES)
    private var frames = 0L
    private var scratch = ByteArray(0)

    fun write(
        out: OutputStream,
        header: FrameHeader,
        payload: ByteArray,
    ) {
        val sealed = header.copy(payloadLength = header.payloadLength + TAG_BYTES)
        val wire = scratch(sealed.payloadLength)
        start(Cipher.ENCRYPT_MODE, sealed)
        cipher.doFinal(payload, 0, header.payloadLength, wire, 0)
        FrameCodec.write(out, sealed, wire)
    }

    /**
     * Membuka satu frame ke [buffer]; null bila stream berakhir tepat di batas frame. Melempar IOException
     * bila frame tidak sah, dan sambungannya harus ditutup.
     */
    fun read(
        input: InputStream,
        buffer: ByteArray,
    ): FrameHeader? {
        val wire = scratch(FrameCodec.MAX_PAYLOAD + TAG_BYTES)
        val sealed = FrameCodec.read(input, wire) ?: return null
        val length = sealed.payloadLength - TAG_BYTES
        if (length < 0 || length > buffer.size) throw IOException("Panjang frame tidak sah: $length")
        try {
            start(Cipher.DECRYPT_MODE, sealed)
            cipher.doFinal(wire, 0, sealed.payloadLength, buffer, 0)
        } catch (e: GeneralSecurityException) {
            throw IOException("Frame video tidak sah", e)
        }
        return sealed.copy(payloadLength = length)
    }

    private fun start(
        mode: Int,
        header: FrameHeader,
    ) {
        ByteBuffer.wrap(nonce).putLong(COUNTER_AT, frames++)
        cipher.init(mode, key, GCMParameterSpec(TAG_BYTES * Byte.SIZE_BITS, nonce))
        cipher.updateAAD(FrameCodec.header(header))
    }

    // Dipakai ulang antar-frame; hanya tumbuh bila ada frame yang lebih besar.
    private fun scratch(size: Int): ByteArray {
        if (scratch.size < size) scratch = ByteArray(maxOf(size, SMALLEST_SCRATCH))
        return scratch
    }
}
