package dev.foldcam.remote.media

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
) : FrameDecoder {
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

    override fun decode(
        data: ByteArray,
        length: Int,
        timestampUs: Long,
    ): Boolean {
        // Dibatasi: pemanggil memegang lock yang juga dipakai saat Surface dilepas.
        repeat(INPUT_ATTEMPTS) {
            val index = codec.dequeueInputBuffer(TIMEOUT_US)
            if (index >= 0) {
                codec.getInputBuffer(index)!!.put(data, 0, length)
                codec.queueInputBuffer(index, 0, length, timestampUs, 0)
                return true
            }
        }
        return false
    }

    override fun release() {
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
                val first = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (first < 0) continue
                codec.releaseOutputBuffer(skipToNewest(first, info), true)
                onRendered()
            }
        } catch (e: IllegalStateException) {
            Log.w("FoldCam", "Decoder berhenti", e)
        }
    }

    private fun skipToNewest(
        first: Int,
        info: MediaCodec.BufferInfo,
    ): Int {
        var latest = first
        while (true) {
            val newer = codec.dequeueOutputBuffer(info, 0)
            if (newer < 0) return latest
            codec.releaseOutputBuffer(latest, false)
            latest = newer
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val INPUT_ATTEMPTS = 20
    }
}
