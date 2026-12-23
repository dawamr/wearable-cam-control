package dev.wearcam.remote.media

import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import dev.wearcam.remote.protocol.VideoProfile
import java.nio.ByteBuffer

/** Encoder H.264 dengan input Surface; hasilnya masuk ke [queue]. */
class AvcEncoder(
    profile: VideoProfile,
    private val queue: SendQueue,
) {
    private val thread = HandlerThread("wearcam-encoder").apply { start() }
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private var config: ByteArray? = null
    private val gate = StopGate()

    val inputSurface: Surface

    init {
        codec.setCallback(Callback(), Handler(thread.looper))
        try {
            codec.configure(format(profile, baseline = true), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Encoder menolak Baseline, memakai profil bawaan", e)
            codec.reset()
            codec.setCallback(Callback(), Handler(thread.looper))
            codec.configure(format(profile, baseline = false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        inputSurface = codec.createInputSurface()
        codec.start()
    }

    fun requestKeyframe() {
        runCatching { codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
    }

    fun release() {
        gate.stop { runCatching { codec.stop() } }
        codec.release()
        inputSurface.release()
        thread.quitSafely()
    }

    private fun format(
        profile: VideoProfile,
        baseline: Boolean,
    ) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, profile.side, profile.side).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, profile.bitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, profile.fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        setInteger(MediaFormat.KEY_PRIORITY, 0)
        if (baseline) {
            setInteger(MediaFormat.KEY_PROFILE, CodecProfileLevel.AVCProfileBaseline)
            setInteger(MediaFormat.KEY_LEVEL, CodecProfileLevel.AVCLevel31)
        }
    }

    private inner class Callback : MediaCodec.Callback() {
        override fun onOutputBufferAvailable(
            codec: MediaCodec,
            index: Int,
            info: MediaCodec.BufferInfo,
        ) = gate.whileRunning { deliver(codec, index, info) }

        private fun deliver(
            codec: MediaCodec,
            index: Int,
            info: MediaCodec.BufferInfo,
        ) {
            val buffer = codec.getOutputBuffer(index) ?: return
            buffer.position(info.offset)
            buffer.limit(info.offset + info.size)
            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                config = buffer.toBytes()
            } else if (info.size > 0) {
                val keyframe = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                queue.offer(buffer, config, info.presentationTimeUs, keyframe)
            }
            codec.releaseOutputBuffer(index, false)
        }

        override fun onOutputFormatChanged(
            codec: MediaCodec,
            format: MediaFormat,
        ) = gate.whileRunning { keepConfig(format) }

        private fun keepConfig(format: MediaFormat) {
            if (config != null) return
            val sps = format.getByteBuffer("csd-0") ?: return
            val pps = format.getByteBuffer("csd-1")
            config = sps.duplicate().toBytes() + (pps?.duplicate()?.toBytes() ?: ByteArray(0))
        }

        override fun onInputBufferAvailable(
            codec: MediaCodec,
            index: Int,
        ) = Unit

        override fun onError(
            codec: MediaCodec,
            e: MediaCodec.CodecException,
        ) {
            Log.e(TAG, "Encoder error", e)
        }

        private fun ByteBuffer.toBytes() = ByteArray(remaining()).also { get(it) }
    }

    private companion object {
        const val TAG = "WearCam"
    }
}
