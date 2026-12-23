package dev.wearcam.remote.transport

import dev.wearcam.remote.protocol.Auth
import dev.wearcam.remote.protocol.Channel
import dev.wearcam.remote.protocol.ControlCodec
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.protocol.PROTOCOL_VERSION
import dev.wearcam.remote.protocol.RejectReason
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** HP tidak (lagi) mengenal jam ini. */
class UnpairedException : IOException("Jam belum dipasangkan dengan HP ini")

/** Versi protokol kedua aplikasi berbeda. */
class VersionException : IOException("Versi aplikasi HP dan jam berbeda")

/**
 * Jabat tangan per sambungan: jam mengirim Hello, HP membuktikan diri lewat Challenge, lalu jam lewat
 * Proof. Kunci tidak pernah dikirim; keduanya mendapat kunci sesi untuk menandai pesan kontrol.
 */
object Handshake {
    class Accepted(
        val watchId: String,
        val channel: Channel,
        val sessionKey: ByteArray,
    )

    /** Sisi jam. Mengembalikan kunci sesi; melempar IOException bila HP menolak atau tidak bisa dipercaya. */
    fun client(
        connection: Connection,
        watchId: String,
        channel: Channel,
        key: ByteArray,
    ): ByteArray {
        val nonce = Auth.newNonce()
        connection.send(ControlMessage.Hello(PROTOCOL_VERSION, watchId, channel, nonce))
        val challenge = challengeFrom(connection.receive())
        if (!same(Auth.phoneProof(key, channel, nonce, challenge.nonce), challenge.proof)) {
            throw IOException("HP tidak memegang kunci pasangan")
        }
        connection.send(ControlMessage.Proof(Auth.watchProof(key, channel, nonce, challenge.nonce)))
        return Auth.sessionKey(key, channel, nonce, challenge.nonce)
    }

    /** Sisi HP. null berarti ditolak; jam yang belum dikenal atau beda versi diberi tahu alasannya. */
    fun server(
        connection: Connection,
        channel: Channel,
        keyFor: (watchId: String) -> ByteArray?,
    ): Accepted? {
        val hello = connection.receive() as? ControlMessage.Hello ?: return null
        val key = keyFor(hello.watchId)
        return when {
            hello.protocolVersion != PROTOCOL_VERSION -> reject(connection, RejectReason.VERSION)
            hello.channel != channel -> null
            key == null -> reject(connection, RejectReason.UNPAIRED)
            else -> prove(connection, hello, key)
        }
    }

    private fun prove(
        connection: Connection,
        hello: ControlMessage.Hello,
        key: ByteArray,
    ): Accepted? {
        val nonce = Auth.newNonce()
        val proof = Auth.phoneProof(key, hello.channel, hello.nonce, nonce)
        connection.send(ControlMessage.Challenge(nonce, proof))
        val expected = Auth.watchProof(key, hello.channel, hello.nonce, nonce)
        val answer = connection.receive() as? ControlMessage.Proof
        return if (answer != null && same(expected, answer.proof)) {
            Accepted(hello.watchId, hello.channel, Auth.sessionKey(key, hello.channel, hello.nonce, nonce))
        } else {
            null
        }
    }

    private fun reject(
        connection: Connection,
        reason: RejectReason,
    ): Accepted? {
        connection.send(ControlMessage.Rejected(reason))
        return null
    }

    private fun challengeFrom(message: ControlMessage?): ControlMessage.Challenge {
        if (message is ControlMessage.Rejected) {
            throw if (message.reason == RejectReason.UNPAIRED) UnpairedException() else VersionException()
        }
        return message as? ControlMessage.Challenge ?: throw IOException("HP tidak membalas")
    }

    private fun same(
        expected: String,
        actual: String,
    ) = MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())
}

internal fun Connection.send(message: ControlMessage) {
    output.write((ControlCodec.encode(message) + "\n").toByteArray())
    output.flush()
}

internal fun Connection.receive(): ControlMessage? = ControlCodec.readLine(input)?.let(ControlCodec::decode)

/** Baca RFCOMM tidak punya batas waktu, jadi sambungan ditutup bila lawan diam. */
internal fun <T> Connection.withDeadline(
    timeoutMs: Long,
    block: () -> T,
): T {
    val done = CountDownLatch(1)
    thread(name = "wearcam-deadline", isDaemon = true) {
        if (!done.await(timeoutMs, TimeUnit.MILLISECONDS)) close()
    }
    return try {
        block()
    } finally {
        done.countDown()
    }
}
