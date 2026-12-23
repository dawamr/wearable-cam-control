package dev.wearcam.remote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException

class FrameCodecTest {
    private val header = FrameHeader(7, 123_456L, true, 3)

    private fun encode(
        header: FrameHeader,
        payload: ByteArray,
    ): ByteArray = ByteArrayOutputStream().also { FrameCodec.write(it, header, payload) }.toByteArray()

    @Test
    fun roundTrip() {
        val bytes = encode(header, byteArrayOf(1, 2, 3, 99))
        assertEquals(20, bytes.size)

        val buffer = ByteArray(16)
        assertEquals(header, FrameCodec.read(ByteArrayInputStream(bytes), buffer))
        assertArrayEquals(byteArrayOf(1, 2, 3), buffer.copyOf(3))
    }

    @Test
    fun twoFramesBackToBack() {
        val second = FrameHeader(8, 156_789L, false, 1)
        val input = ByteArrayInputStream(encode(header, byteArrayOf(1, 2, 3)) + encode(second, byteArrayOf(9)))
        val buffer = ByteArray(16)

        assertEquals(header, FrameCodec.read(input, buffer))
        assertEquals(second, FrameCodec.read(input, buffer))
        assertNull(FrameCodec.read(input, buffer))
    }

    @Test
    fun truncatedHeaderThrows() {
        val bytes = encode(header, byteArrayOf(1, 2, 3)).copyOf(FrameCodec.HEADER_SIZE - 1)
        assertThrows(EOFException::class.java) { FrameCodec.read(ByteArrayInputStream(bytes), ByteArray(16)) }
    }

    @Test
    fun truncatedPayloadThrows() {
        val bytes = encode(header, byteArrayOf(1, 2, 3)).copyOf(FrameCodec.HEADER_SIZE + 2)
        assertThrows(EOFException::class.java) { FrameCodec.read(ByteArrayInputStream(bytes), ByteArray(16)) }
    }

    @Test
    fun negativeLengthThrows() {
        assertRejectedBeforePayload(length = -1)
    }

    @Test
    fun lengthLargerThanBufferThrows() {
        assertRejectedBeforePayload(length = 17)
    }

    @Test
    fun oneByteAtATimeStream() {
        val trickle =
            object : FilterInputStream(ByteArrayInputStream(encode(header, byteArrayOf(1, 2, 3)))) {
                override fun read(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ) = super.read(b, off, minOf(len, 1))
            }
        val buffer = ByteArray(16)

        assertEquals(header, FrameCodec.read(trickle, buffer))
        assertArrayEquals(byteArrayOf(1, 2, 3), buffer.copyOf(3))
    }

    private fun assertRejectedBeforePayload(length: Int) {
        val bytes = encode(FrameHeader(1, 0L, false, 0), ByteArray(0))
        for (i in 0 until 4) bytes[13 + i] = (length ushr (24 - i * 8)).toByte()
        val input = ByteArrayInputStream(bytes + ByteArray(32))

        val error = assertThrows(IOException::class.java) { FrameCodec.read(input, ByteArray(16)) }
        assertEquals(false, error is EOFException)
        assertEquals(32, input.available())
    }
}
