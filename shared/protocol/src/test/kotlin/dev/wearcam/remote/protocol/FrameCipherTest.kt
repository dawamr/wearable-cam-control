package dev.wearcam.remote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class FrameCipherTest {
    private val key = ByteArray(32) { it.toByte() }
    private val picture = "gambar layar yang tidak boleh terbaca".toByteArray()
    private val header = FrameHeader(7, 123_456L, true, picture.size)

    private fun wire(
        cipher: FrameCipher = FrameCipher(key),
        payload: ByteArray = picture,
    ): ByteArray = ByteArrayOutputStream().also { cipher.write(it, header, payload) }.toByteArray()

    private fun ByteArray.holds(part: ByteArray): Boolean {
        val starts = 0..size - part.size
        return starts.any { copyOfRange(it, it + part.size).contentEquals(part) }
    }

    private fun rejects(
        bytes: ByteArray,
        opener: FrameCipher = FrameCipher(key),
    ) = assertThrows(IOException::class.java) { opener.read(ByteArrayInputStream(bytes), ByteArray(1024)) }

    @Test
    fun whatIsWrittenCanBeReadBack() {
        val input = ByteArrayInputStream(wire())
        val opener = FrameCipher(key)
        val buffer = ByteArray(1024)

        assertEquals(header, opener.read(input, buffer))
        assertArrayEquals(picture, buffer.copyOf(picture.size))
        assertNull(opener.read(input, buffer))
    }

    @Test
    fun thePictureIsNotOnTheWire() {
        assertFalse(wire().holds(picture.copyOf(8)))
    }

    @Test
    fun onlyTheUsedPartOfAReusedBufferIsSent() {
        val reused = picture + ByteArray(100) { 1 }

        assertEquals(wire().size, wire(payload = reused).size)
    }

    @Test
    fun theSamePictureLooksDifferentEveryFrameAndEveryConnection() {
        val sender = FrameCipher(key)

        assertFalse(wire(sender).contentEquals(wire(sender)))
        assertFalse(wire().contentEquals(wire(FrameCipher(ByteArray(32)))))
    }

    @Test
    fun aChangedPictureOrHeaderIsRejected() {
        val bytes = wire()
        listOf(0, FrameCodec.HEADER_SIZE, bytes.lastIndex).forEach { at ->
            rejects(bytes.copyOf().also { it[at] = (it[at] + 1).toByte() })
        }
    }

    @Test
    fun aReplayedFrameIsRejected() {
        val bytes = wire()
        val opener = FrameCipher(key)
        val input = ByteArrayInputStream(bytes + bytes)
        val buffer = ByteArray(1024)
        opener.read(input, buffer)

        assertThrows(IOException::class.java) { opener.read(input, buffer) }
    }

    @Test
    fun anotherKeyCannotOpenIt() {
        rejects(wire(), FrameCipher(ByteArray(32)))
    }

    @Test
    fun aFrameSentInTheClearIsRejected() {
        rejects(ByteArrayOutputStream().also { FrameCodec.write(it, header, picture) }.toByteArray())
    }
}
