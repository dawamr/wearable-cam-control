package dev.foldcam.remote.media

import dev.foldcam.remote.protocol.FrameCodec
import dev.foldcam.remote.protocol.FrameHeader
import dev.foldcam.remote.protocol.VideoProfile
import dev.foldcam.remote.transport.Connection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class VideoReceiverTest {
    private val phone = PipedOutputStream()
    private val link = PipedInputStream(phone, 65_536).let { Connection(it, PipedOutputStream()) { it.close() } }
    private val ends = CopyOnWriteArrayList<Throwable?>()
    private val ended = CountDownLatch(1)
    private val decoded = CopyOnWriteArrayList<Long>()
    private var released = false

    private val decoder =
        object : FrameDecoder {
            override fun decode(
                data: ByteArray,
                length: Int,
                timestampUs: Long,
            ): Boolean = decoded.add(timestampUs)

            override fun release() {
                released = true
            }
        }

    private fun receiver() =
        VideoReceiver(link, VideoProfile.WIFI, onFps = {}) {
            ends.add(it)
            ended.countDown()
        }

    private fun send(
        timestamp: Long,
        keyframe: Boolean,
    ) = FrameCodec.write(phone, FrameHeader(timestamp.toInt(), timestamp, keyframe, 1), byteArrayOf(1))

    @Test
    fun receiverReportsEndOnceWhenStreamCloses() {
        val receiver = receiver()

        phone.close()

        assertTrue(ended.await(2, TimeUnit.SECONDS))
        receiver.close()
        assertEquals(1, ends.size)
        assertNull(ends.first())
    }

    @Test
    fun decodingStartsAtTheFirstKeyframeAfterTheSurfaceArrives() {
        val receiver = receiver()
        receiver.setTarget { decoder }

        send(1, keyframe = false)
        send(2, keyframe = true)
        send(3, keyframe = false)
        phone.close()

        assertTrue(ended.await(2, TimeUnit.SECONDS))
        assertEquals(listOf(2L, 3L), decoded.toList())
        receiver.close()
        assertTrue(released)
    }

    @Test
    fun closingItOurselvesReportsNoEnd() {
        val receiver = receiver()

        receiver.close()

        assertTrue(!ended.await(300, TimeUnit.MILLISECONDS))
    }
}
