package dev.foldcam.remote.spike

import dev.foldcam.remote.protocol.FrameCodec
import dev.foldcam.remote.protocol.FrameHeader
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/** [data] berasal dari pool dan bisa lebih panjang dari header.payloadLength. */
class QueuedFrame(
    val header: FrameHeader,
    val data: ByteArray,
)

/**
 * Antrean terbatas antara encoder dan socket. P-frame bergantung pada frame sebelumnya, jadi
 * begitu satu frame terpaksa dibuang, semua frame dibuang sampai keyframe berikutnya.
 */
class SendQueue(
    private val capacity: Int = 2,
    private val onNeedKeyframe: () -> Unit,
) {
    private val lock = Object()
    private val frames = ArrayDeque<QueuedFrame>()
    private val pool = ArrayDeque<ByteArray>()
    private var sequence = 0
    private var waitingForKeyframe = true

    // Diagnostik M0.
    val offered = AtomicInteger()
    val rejected = AtomicInteger()

    val isBackedUp: Boolean
        get() = synchronized(lock) { frames.isNotEmpty() }

    fun offer(
        data: ByteBuffer,
        config: ByteArray?,
        timestampUs: Long,
        isKeyframe: Boolean,
    ): Boolean {
        var requestKeyframe = false
        val accepted =
            synchronized(lock) {
                val number = sequence++
                val prefix = if (isKeyframe) config?.size ?: 0 else 0
                val length = prefix + data.remaining()
                when {
                    waitingForKeyframe && !isKeyframe -> false
                    length > FrameCodec.MAX_PAYLOAD || (!isKeyframe && frames.size >= capacity) -> {
                        waitingForKeyframe = true
                        requestKeyframe = true
                        false
                    }
                    else -> {
                        // Keyframe berdiri sendiri, jadi frame lama yang belum terkirim tidak berguna lagi.
                        if (isKeyframe && frames.size >= capacity) {
                            while (frames.isNotEmpty()) pool.addLast(frames.removeFirst().data)
                        }
                        val buffer = buffer(length)
                        if (prefix > 0) config!!.copyInto(buffer)
                        data.get(buffer, prefix, data.remaining())
                        frames.addLast(QueuedFrame(FrameHeader(number, timestampUs, isKeyframe, length), buffer))
                        waitingForKeyframe = false
                        lock.notifyAll()
                        true
                    }
                }
            }
        offered.incrementAndGet()
        if (!accepted) rejected.incrementAndGet()
        if (requestKeyframe) onNeedKeyframe()
        return accepted
    }

    /** Memblokir sampai ada frame; hentikan thread pengirim dengan interrupt. */
    fun take(): QueuedFrame =
        synchronized(lock) {
            while (frames.isEmpty()) lock.wait()
            frames.removeFirst()
        }

    fun recycle(frame: QueuedFrame) {
        synchronized(lock) { if (pool.size <= capacity) pool.addLast(frame.data) }
    }

    private fun buffer(length: Int): ByteArray {
        val reusable = pool.removeFirstOrNull()
        return if (reusable != null && reusable.size >= length) reusable else ByteArray(maxOf(length, MIN_BUFFER))
    }

    private companion object {
        const val MIN_BUFFER = 64 * 1024
    }
}
