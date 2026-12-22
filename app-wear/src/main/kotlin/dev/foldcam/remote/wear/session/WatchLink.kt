package dev.foldcam.remote.wear.session

import android.view.Surface
import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.media.VideoReceiver
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.VideoProfile
import dev.foldcam.remote.transport.Link
import java.io.Closeable
import java.io.IOException
import kotlin.concurrent.thread

/** Satu sambungan ke HP: video dan kontrol. */
interface WatchLink : Closeable {
    val transport: TransportKind

    /** Alamat Wi-Fi HP saat sambungan dibuka; null bila tidak ada. */
    val host: String?

    /** Callback datang dari thread latar. */
    interface Events {
        fun message(message: ControlMessage)

        fun fps(value: Int)

        /** Kontrol putus. */
        fun lost()

        /** Aliran video berakhir; HP juga melakukan ini pada video Bluetooth saat video Wi-Fi tersambung. */
        fun videoLost()
    }

    fun start(events: Events)

    /** Memblokir. Melempar IOException bila sambungan putus. */
    fun send(message: ControlMessage)

    fun setSurface(surface: Surface?)
}

class AndroidWatchLink(
    private val link: Link,
) : WatchLink {
    override val transport = link.transport
    override val host = link.host
    private var receiver: VideoReceiver? = null
    private var surface: Surface? = null

    override fun start(events: WatchLink.Events) {
        val profile = if (transport == TransportKind.WIFI) VideoProfile.WIFI else VideoProfile.BLUETOOTH
        receiver =
            VideoReceiver(link.video, profile, events::fps) { events.videoLost() }
                .also { it.setSurface(surface) }
        thread(name = "foldcam-control") {
            try {
                link.control.readLoop(events::message)
            } catch (_: IOException) {
                // Sama dengan akhir aliran: sambungan hilang.
            }
            events.lost()
        }
    }

    override fun send(message: ControlMessage) = link.control.send(message)

    override fun setSurface(surface: Surface?) {
        this.surface = surface
        receiver?.setSurface(surface)
    }

    override fun close() {
        receiver?.close()
        link.close()
    }
}
