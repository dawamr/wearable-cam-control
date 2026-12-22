package dev.foldcam.remote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class AuthTest {
    private val key = Auth.newKey()
    private val session = Auth.sessionKey(key, Channel.CONTROL, "w", "p")
    private val phone = LineSigner(session, Side.PHONE)
    private val watch = LineSigner(session, Side.WATCH)

    @Test
    fun proofsDifferBySideChannelAndNonce() {
        val proof = Auth.phoneProof(key, Channel.CONTROL, "w", "p")

        assertEquals(proof, Auth.phoneProof(key, Channel.CONTROL, "w", "p"))
        assertNotEquals(proof, Auth.watchProof(key, Channel.CONTROL, "w", "p"))
        assertNotEquals(proof, Auth.phoneProof(key, Channel.VIDEO, "w", "p"))
        assertNotEquals(proof, Auth.phoneProof(key, Channel.CONTROL, "x", "p"))
        assertNotEquals(proof, Auth.phoneProof(Auth.newKey(), Channel.CONTROL, "w", "p"))
        assertEquals(32, key.size)
        assertNotEquals(Auth.newNonce(), Auth.newNonce())
        assertArrayEquals(session, Auth.sessionKey(key, Channel.CONTROL, "w", "p"))
    }

    @Test
    fun signedLineRoundTrips() {
        assertEquals(ControlMessage.Shutter("a"), phone.verify(watch.sign(ControlMessage.Shutter("a"))))
        assertEquals(ControlMessage.CommandOk("a"), watch.verify(phone.sign(ControlMessage.CommandOk("a"))))
    }

    @Test
    fun tamperedLineIsRejected() {
        val line = watch.sign(ControlMessage.Shutter("a"))

        assertThrows(IOException::class.java) { phone.verify(line.replace("\"a\"", "\"b\"")) }
    }

    @Test
    fun replayedLineIsRejected() {
        val line = watch.sign(ControlMessage.Shutter("a"))
        phone.verify(line)

        assertThrows(IOException::class.java) { phone.verify(line) }
    }

    @Test
    fun ownLineReflectedBackIsRejected() {
        assertThrows(IOException::class.java) { watch.verify(watch.sign(ControlMessage.Ping(1))) }
    }

    @Test
    fun unsignedLineIsRejected() {
        assertThrows(IOException::class.java) { phone.verify(ControlCodec.encode(ControlMessage.Shutter("a"))) }
        assertThrows(IOException::class.java) { phone.verify("x y z") }
    }

    @Test
    fun versionTwoHelloStillDecodes() {
        val old = ControlCodec.decode("""{"type":"hello","protocolVersion":2,"token":"x"}""")

        assertEquals(2, (old as ControlMessage.Hello).protocolVersion)
    }
}
