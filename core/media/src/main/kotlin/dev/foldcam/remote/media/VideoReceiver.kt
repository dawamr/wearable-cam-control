package dev.foldcam.remote.media

import android.view.Surface
import dev.foldcam.remote.protocol.FrameCodec
import dev.foldcam.remote.protocol.FrameHeader
import dev.foldcam.remote.protocol.VideoProfile
import dev.foldcam.remote.transport.Connection
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

internal interface FrameDecoder {
    /** False bila frame tidak diterima decoder; penerima lalu menunggu keyframe berikutnya. */
    fun decode(
        data: ByteArray,
        length: Int,
        timestampUs: Long,
    ): Boolean

    fun release()
}

/**
 * Membaca frame dari [connection] dan menampilkannya di Surface yang diberikan lewat [setSurface].
 * [onEnd] dipanggil paling banyak sekali bila stream berakhir sendiri (null bila ditutup rapi oleh HP);
 * tidak dipanggil setelah [close]. Callback datang dari thread penerima.
 */
class VideoReceiver(
    private val connection: Connection,
    private val profile: VideoProfile,
    private val onFps: (Int) -> Unit,
    private val onEnd: (Throwable?) -> Unit,
) : Closeable {
    private val lock = Any()
    private val meter = FpsMeter()
    private val finished = AtomicBoolean()
    private var decoder: FrameDecoder? = null
    private var needsKeyframe = true

    // Penerima bisa selesai seketika dan memakai ticker, jadi ticker dibuat lebih dulu.
    private val ticker =
        thread(name = "foldcam-fps", isDaemon = true) {
            try {
                while (!finished.get()) {
                    Thread.sleep(TICK_MS)
                    if (!finished.get()) onFps(meter.currentFps(nowMs()))
                }
            } catch (_: InterruptedException) {
                // Penerima selesai.
            }
        }

    private val receiver = thread(name = "foldcam-receive") { receive() }

    /** Kembali setelah decoder lama dilepas, jadi aman dipanggil dari surfaceDestroyed. */
    fun setSurface(surface: Surface?) {
        setTarget(surface?.let { { AvcDecoder(it, profile.side) { meter.onFrame(nowMs()) } } })
    }

    internal fun setTarget(create: (() -> FrameDecoder)?) {
        val failure =
            synchronized(lock) {
                decoder?.release()
                decoder = null
                needsKeyframe = true
                runCatching { if (!finished.get()) decoder = create?.invoke() }.exceptionOrNull()
            }
        if (failure != null) finish(failure)
    }

    override fun close() {
        finished.set(true)
        ticker.interrupt()
        receiver.interrupt()
        connection.close()
        setTarget(null)
    }

    private fun receive() {
        val buffer = ByteArray(FrameCodec.MAX_PAYLOAD)
        val failure =
            try {
                val input = connection.input.buffered(RECEIVE_BUFFER)
                while (!finished.get()) {
                    val header = FrameCodec.read(input, buffer) ?: break
                    show(header, buffer)
                }
                null
            } catch (e: IOException) {
                e
            } catch (e: IllegalStateException) {
                e
            }
        finish(failure)
    }

    private fun show(
        header: FrameHeader,
        data: ByteArray,
    ) {
        synchronized(lock) {
            val target = decoder ?: return
            if (needsKeyframe && !header.isKeyframe) return
            needsKeyframe = !target.decode(data, header.payloadLength, header.captureTimestampUs)
        }
    }

    private fun finish(failure: Throwable?) {
        if (!finished.compareAndSet(false, true)) return
        ticker.interrupt()
        connection.close()
        onEnd(failure)
    }

    private fun nowMs() = System.nanoTime() / NANOS_PER_MS

    private companion object {
        const val TICK_MS = 1_000L
        const val RECEIVE_BUFFER = 65_536
        const val NANOS_PER_MS = 1_000_000L
    }
}
