package dev.foldcam.remote.protocol

import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val ALGORITHM = "HmacSHA256"
private const val KEY_BYTES = 32
private const val NONCE_BYTES = 16
private const val LINE_MAC_BYTES = 16
private const val PARTS = 3

private fun hmac(
    key: ByteArray,
    text: String,
): ByteArray = Mac.getInstance(ALGORITHM).apply { init(SecretKeySpec(key, ALGORITHM)) }.doFinal(text.toByteArray())

private fun ByteArray.base64() = Base64.getEncoder().encodeToString(this)

private fun random(size: Int) = ByteArray(size).also(SecureRandom()::nextBytes)

/** Bukti saling memegang kunci per sambungan; kunci sendiri tidak pernah dikirim. */
object Auth {
    fun newKey(): ByteArray = random(KEY_BYTES)

    fun newNonce(): String = random(NONCE_BYTES).base64()

    fun phoneProof(
        key: ByteArray,
        channel: Channel,
        watchNonce: String,
        phoneNonce: String,
    ): String = hmac(key, "phone|$channel|$watchNonce|$phoneNonce").base64()

    fun watchProof(
        key: ByteArray,
        channel: Channel,
        watchNonce: String,
        phoneNonce: String,
    ): String = hmac(key, "watch|$channel|$watchNonce|$phoneNonce").base64()

    /** Kunci enkripsi video, dipisah dari kunci penanda walau berasal dari kunci sesi yang sama. */
    internal fun videoKey(sessionKey: ByteArray): ByteArray = hmac(sessionKey, "video")

    fun sessionKey(
        key: ByteArray,
        channel: Channel,
        watchNonce: String,
        phoneNonce: String,
    ): ByteArray = hmac(key, "session|$channel|$watchNonce|$phoneNonce")
}

enum class Side { PHONE, WATCH }

/**
 * Baris kontrol sesudah jabat tangan: `<urutan> <tanda> <json>`. Tanda mencakup arah dan urutan, jadi
 * baris yang diubah, diputar ulang, atau dipantulkan balik ditolak.
 */
class LineSigner(
    private val sessionKey: ByteArray,
    private val sending: Side,
) {
    private var sent = 0L
    private var received = 0L

    fun sign(message: ControlMessage): String {
        val json = ControlCodec.encode(message)
        val sequence = ++sent
        return "$sequence ${mac(sending, sequence, json)} $json"
    }

    /** Melempar IOException bila baris tidak sah; sambungannya harus ditutup. */
    fun verify(line: String): ControlMessage {
        val parts = line.split(' ', limit = PARTS)
        val sequence = parts.first().toLongOrNull()?.takeIf { parts.size == PARTS && it > received }
        val message = sequence?.takeIf { isSigned(it, parts[1], parts[2]) }?.let { ControlCodec.decode(parts[2]) }
        if (sequence == null || message == null) throw IOException("Baris kontrol tidak sah")
        received = sequence
        return message
    }

    private fun isSigned(
        sequence: Long,
        tag: String,
        json: String,
    ): Boolean {
        val peer = if (sending == Side.PHONE) Side.WATCH else Side.PHONE
        return MessageDigest.isEqual(mac(peer, sequence, json).toByteArray(), tag.toByteArray())
    }

    private fun mac(
        side: Side,
        sequence: Long,
        json: String,
    ) = hmac(sessionKey, "$side|$sequence|$json").copyOf(LINE_MAC_BYTES).base64()
}
