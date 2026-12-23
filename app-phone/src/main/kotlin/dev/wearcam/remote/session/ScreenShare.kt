package dev.wearcam.remote.session

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.media.VideoSender
import dev.wearcam.remote.media.VirtualScreen
import dev.wearcam.remote.protocol.VideoProfile
import dev.wearcam.remote.transport.Connection
import java.io.Closeable
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch

/** Layar HP yang dibagikan, dengan paling banyak satu pengirim video. */
internal class ScreenShare(
    context: Context,
    private val projection: MediaProjection,
    private val manager: SessionManager,
    onStopped: () -> Unit,
) : VirtualScreen,
    Closeable {
    private val lock = Any()
    private var sender: VideoSender? = null
    private var owner: Connection? = null
    private val gate = FrameGate<Surface> { display.surface = it }
    private val densityDpi: Int
    private val display: VirtualDisplay

    override var width = 0
        private set
    override var height = 0
        private set

    init {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        width = metrics.widthPixels
        height = metrics.heightPixels
        densityDpi = metrics.densityDpi
        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() = onStopped()

                override fun onCapturedContentResize(
                    width: Int,
                    height: Int,
                ) = resize(width, height)
            },
            Handler(Looper.getMainLooper()),
        )
        display =
            checkNotNull(
                projection.createVirtualDisplay(
                    "wearcam",
                    width,
                    height,
                    densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    null,
                    null,
                    null,
                ),
            )
    }

    override fun attach(surface: Surface?) = gate.attach(surface)

    /** Frame hanya mengalir selagi [inFront]; di awal dianggap tidak. */
    fun cameraInFront(inFront: Boolean) = gate.allow(inFront)

    /** Memblokir selama [connection] menonton. Penonton baru menggantikan yang lama. */
    fun serve(
        profile: VideoProfile,
        connection: Connection,
        sessionKey: ByteArray,
    ) {
        val closed = CountDownLatch(1)
        val next =
            synchronized(lock) {
                sender?.close()
                owner = connection
                VideoSender(profile, this, connection.output, sessionKey) {
                    connection.close()
                    released(connection)
                    closed.countDown()
                }.also {
                    sender = it
                    manager.watchAttached(
                        if (profile == VideoProfile.WIFI) TransportKind.WIFI else TransportKind.BLUETOOTH,
                    )
                }
            }
        // Layar diam tidak menulis apa pun, jadi jam yang pergi hanya terlihat dari sisi baca.
        awaitEnd(connection)
        next.close()
        closed.await()
    }

    /** Memutus penonton, mis. karena kanal kontrolnya mati. */
    fun drop() {
        synchronized(lock) { owner?.close() }
    }

    /** Frame yang dikirim sejak panggilan sebelumnya. */
    fun takeSentCount(): Int = synchronized(lock) { sender?.takeSentCount() ?: 0 }

    private fun resize(
        newWidth: Int,
        newHeight: Int,
    ) {
        synchronized(lock) {
            if (newWidth == width && newHeight == height) return
            width = newWidth
            height = newHeight
            display.resize(width, height, densityDpi)
            sender?.resize(width, height)
        }
    }

    private fun released(connection: Connection) {
        synchronized(lock) {
            if (owner !== connection) return
            owner = null
            sender = null
            manager.watchDetached()
        }
    }

    private fun awaitEnd(connection: Connection) {
        try {
            while (connection.input.read() >= 0) Unit
        } catch (_: SocketTimeoutException) {
            awaitEnd(connection)
        } catch (_: IOException) {
            // Sambungan ditutup.
        }
    }

    override fun close() {
        synchronized(lock) { sender?.close() }
        display.release()
        projection.stop()
    }
}
