package dev.wearcam.remote.media

import android.view.Surface
import dev.wearcam.remote.protocol.FrameCipher
import dev.wearcam.remote.protocol.VideoProfile
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Layar yang dibagikan; [attach] mengarahkan isinya ke [Surface], atau melepasnya bila null. */
interface VirtualScreen {
    val width: Int
    val height: Int

    fun attach(surface: Surface?)
}

/**
 * Mengirim [screen] ke [out] sebagai H.264 terenkripsi sampai [close] atau sampai [out] gagal.
 * [onClosed] dipanggil tepat sekali; pemanggil menutup sambungannya di situ.
 */
class VideoSender(
    profile: VideoProfile,
    private val screen: VirtualScreen,
    private val out: OutputStream,
    /** Kunci sesi sambungan [out]; satu pengirim per sambungan. */
    sessionKey: ByteArray,
    private val onClosed: () -> Unit,
) : Closeable {
    private val cipher = FrameCipher(sessionKey)
    private val lock = Any()
    private val closed = AtomicBoolean()
    private val sent = AtomicInteger()
    private val queue: SendQueue = SendQueue { encoder.requestKeyframe() }
    private val encoder: AvcEncoder = AvcEncoder(profile, queue)
    private val cropper: GlCropper =
        try {
            GlCropper(encoder.inputSurface, profile.side, screen.width, screen.height, FramePacer(profile.fps)) {
                queue.isBackedUp
            }
        } catch (e: IllegalStateException) {
            encoder.release()
            throw e
        }
    private val sender = thread(name = "wearcam-sender", start = false) { send() }

    init {
        sender.start()
        screen.attach(cropper.surface)
    }

    /** Dipanggil saat ukuran layar berubah (HP dibuka atau dilipat). */
    fun resize(
        width: Int,
        height: Int,
    ) {
        synchronized(lock) { if (!closed.get()) cropper.resize(width, height) }
    }

    /** Frame yang dikirim sejak panggilan sebelumnya. */
    fun takeSentCount(): Int = sent.getAndSet(0)

    override fun close() {
        synchronized(lock) {
            if (!closed.compareAndSet(false, true)) return
            screen.attach(null)
            // Stream mentah, bukan buffernya: menutup buffer ikut flush dan bisa tertahan.
            runCatching { out.close() }
            stopSender(sender)
            cropper.release()
            encoder.release()
        }
        onClosed()
    }

    private fun send() {
        val buffered = BufferedOutputStream(out, SEND_BUFFER)
        try {
            while (!closed.get()) {
                val frame = queue.take()
                cipher.write(buffered, frame.header, frame.data)
                sent.incrementAndGet()
                queue.recycle(frame)
            }
        } catch (_: InterruptedException) {
            // Sink dilepas.
        } catch (_: IOException) {
            close()
        }
    }

    private companion object {
        const val SEND_BUFFER = 65_536
    }
}
