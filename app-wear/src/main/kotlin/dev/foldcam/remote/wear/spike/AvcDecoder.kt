package dev.foldcam.remote.wear.spike

import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import kotlin.concurrent.thread

/** Decoder H.264 ke [surface]. Bila beberapa output menumpuk, hanya yang terbaru yang ditampilkan. */
class AvcDecoder(
    surface: Surface,
    side: Int,
    private val onRendered: () -> Unit,
) {
    private val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)

    @Volatile
    private var running = true
    private val output: Thread

    init {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, side, side)
        format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        format.setInteger(MediaFormat.KEY_PRIORITY, 0)
        codec.configure(format, surface, null, 0)
        codec.start()
        output = thread(name = "foldcam-render") { render() }
    }

    fun decode(
        data: ByteArray,
        length: Int,
        timestampUs: Long,
    ) {
        while (running) {
            val index = codec.dequeueInputBuffer(TIMEOUT_US)
            if (index < 0) continue
            codec.getInputBuffer(index)!!.put(data, 0, length)
            codec.queueInputBuffer(index, 0, length, timestampUs, 0)
            return
        }
    }

    fun release() {
        running = false
        // Thread penerima biasanya sudah di-interrupt saat sampai di sini.
        joinThroughInterrupt(output)
        runCatching { codec.stop() }
        codec.release()
    }

    private fun render() {
        val info = MediaCodec.BufferInfo()
        try {
            while (running) {
                var latest = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (latest < 0) continue
                while (true) {
                    val newer = codec.dequeueOutputBuffer(info, 0)
                    if (newer < 0) break
                    codec.releaseOutputBuffer(latest, false)
                    latest = newer
                }
                codec.releaseOutputBuffer(latest, true)
                onRendered()
            }
        } catch (e: IllegalStateException) {
            Log.w("FoldCamSpike", "Decoder berhenti", e)
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}

/** Menunggu [worker] selesai tanpa melempar, lalu mengembalikan status interrupt pemanggil. */
fun joinThroughInterrupt(worker: Thread) {
    val interrupted = Thread.interrupted()
    worker.join()
    if (interrupted) Thread.currentThread().interrupt()
}
