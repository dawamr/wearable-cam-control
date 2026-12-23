package dev.wearcam.remote.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class SendQueueTest {
    private var keyframeRequests = 0
    private val queue = SendQueue(capacity = 2) { keyframeRequests++ }

    private fun offer(
        keyframe: Boolean,
        value: Int = 1,
        config: ByteArray? = null,
    ) = queue.offer(ByteBuffer.wrap(byteArrayOf(value.toByte())), config, value.toLong(), keyframe)

    @Test
    fun overflowDropsEverythingUntilTheNextKeyframe() {
        assertTrue(offer(keyframe = true))
        assertTrue(offer(keyframe = false))
        assertFalse(offer(keyframe = false))
        assertEquals(1, keyframeRequests)

        queue.recycle(queue.take())
        queue.recycle(queue.take())
        assertFalse(queue.isBackedUp)
        assertFalse(offer(keyframe = false))
        assertEquals(1, keyframeRequests)

        assertTrue(offer(keyframe = true))
        assertEquals(4, queue.take().header.sequence)
    }

    @Test
    fun keyframeAfterOverflowReplacesStaleFrames() {
        offer(keyframe = true, value = 1)
        offer(keyframe = false, value = 2)
        offer(keyframe = false, value = 3)
        assertTrue(offer(keyframe = true, value = 4))

        val frame = queue.take()
        assertEquals(3, frame.header.sequence)
        assertEquals(4L, frame.header.captureTimestampUs)
        assertFalse(queue.isBackedUp)
    }

    @Test
    fun codecConfigIsPrependedToKeyframesOnly() {
        offer(keyframe = true, value = 9, config = byteArrayOf(7, 8))
        offer(keyframe = false, value = 5, config = byteArrayOf(7, 8))

        val key = queue.take()
        assertTrue(key.header.isKeyframe)
        assertEquals(3, key.header.payloadLength)
        assertArrayEquals(byteArrayOf(7, 8, 9), key.data.copyOf(3))

        val delta = queue.take()
        assertEquals(1, delta.header.payloadLength)
        assertEquals(5.toByte(), delta.data[0])
    }
}
