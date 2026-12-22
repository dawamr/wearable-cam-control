package dev.foldcam.remote.transport

import dev.foldcam.remote.protocol.Auth
import dev.foldcam.remote.protocol.Channel
import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.RejectReason
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread

private fun pair(): Pair<Connection, Connection> {
    val toPhone = PipedOutputStream()
    val toWatch = PipedOutputStream()
    val phone = Connection(PipedInputStream(toPhone, 8192), toWatch) { toWatch.close() }
    val watch = Connection(PipedInputStream(toWatch, 8192), toPhone) { toPhone.close() }
    return watch to phone
}

private fun line(message: ControlMessage) = ControlCodec.encode(message) + "\n"

class HandshakeTest {
    private val key = Auth.newKey()

    /** Menjalankan kedua sisi; mengembalikan hasil HP dan hasil (atau kegagalan) jam. */
    private fun exchange(
        watchKey: ByteArray = key,
        channel: Channel = Channel.CONTROL,
        keyFor: (String) -> ByteArray? = { key },
    ): Pair<Handshake.Accepted?, Result<ByteArray>> {
        val (watch, phone) = pair()
        var accepted: Handshake.Accepted? = null
        val server =
            thread {
                accepted = runCatching { Handshake.server(phone, Channel.CONTROL, keyFor) }.getOrNull()
                if (accepted == null) phone.close()
            }
        val client = runCatching { Handshake.client(watch, "w1", channel, watchKey) }
        if (client.isFailure) watch.close()
        server.join(2_000)
        return accepted to client
    }

    @Test(timeout = 5_000)
    fun bothSidesAgreeOnASessionKey() {
        val (accepted, session) = exchange()

        assertEquals("w1", accepted?.watchId)
        assertArrayEquals(accepted?.sessionKey, session.getOrThrow())
    }

    @Test(timeout = 5_000)
    fun wrongKeyIsRejected() {
        val (accepted, client) = exchange(watchKey = Auth.newKey())

        assertNull(accepted)
        assertNotNull(client.exceptionOrNull() as? IOException)
    }

    @Test(timeout = 5_000)
    fun unknownWatchGetsUnpaired() {
        val (accepted, client) = exchange(keyFor = { null })

        assertNull(accepted)
        assertNotNull(client.exceptionOrNull() as? UnpairedException)
    }

    @Test(timeout = 5_000)
    fun wrongChannelIsRejected() {
        val (accepted, client) = exchange(channel = Channel.VIDEO)

        assertNull(accepted)
        assertNotNull(client.exceptionOrNull() as? IOException)
    }

    @Test
    fun oldVersionGetsVersion() {
        val output = ByteArrayOutputStream()
        val old = "{\"type\":\"hello\",\"protocolVersion\":2,\"token\":\"x\"}\n"

        val connection = Connection(ByteArrayInputStream(old.toByteArray()), output) {}

        val accepted = Handshake.server(connection, Channel.CONTROL) { key }

        assertNull(accepted)
        assertEquals(line(ControlMessage.Rejected(RejectReason.VERSION)), output.toString())
    }

    @Test
    fun replayedProofIsRejected() {
        // Bukti dari sambungan lama, dihitung dengan nonce HP yang lain.
        val hello = line(ControlMessage.Hello(3, "w1", Channel.CONTROL, "n"))
        val stale = line(ControlMessage.Proof(Auth.watchProof(key, Channel.CONTROL, "n", "nonce-lama")))
        val input = ByteArrayInputStream((hello + stale).toByteArray())

        assertNull(Handshake.server(Connection(input, ByteArrayOutputStream()) {}, Channel.CONTROL) { key })
    }

    @Test
    fun impostorPhoneIsRejectedByTheWatch() {
        val fake = line(ControlMessage.Challenge("p", "bukan-bukti"))
        val output = ByteArrayOutputStream()
        val connection = Connection(ByteArrayInputStream(fake.toByteArray()), output) {}

        assertThrows(IOException::class.java) { Handshake.client(connection, "w1", Channel.CONTROL, key) }
        val sent = output.toString().trim()

        assertEquals("jam tidak boleh mengirim buktinya", 1, sent.lines().size)
    }
}
