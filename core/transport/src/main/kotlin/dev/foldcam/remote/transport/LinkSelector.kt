package dev.foldcam.remote.transport

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val WELCOME_TIMEOUT_MS = 5_000L

data class Link(
    val transport: TransportKind,
    val video: Connection,
    val control: ControlClient,
) : Closeable {
    override fun close() {
        video.close()
        control.close()
    }
}

/**
 * Membuka kanal kontrol lewat Bluetooth, membaca alamat Wi-Fi HP, lalu memilih jalur: TCP bila
 * tersambung, selain itu RFCOMM.
 */
class LinkSelector(
    private val connectors: Connectors,
    private val welcomeTimeoutMs: Long = WELCOME_TIMEOUT_MS,
) {
    /** Memblokir. Melempar IOException bila HP tidak bisa dihubungi. */
    fun open(): Link {
        val control = connectors.bluetoothControl()
        var opened = false
        try {
            val host = readWelcome(control).host
            val link = host?.let(::openWifi)
            if (link != null) {
                // Pesan Bluetooth bisa membekukan preview Wi-Fi, jadi kanal ini tidak dipakai lagi.
                control.close()
            }
            val result = link ?: Link(TransportKind.BLUETOOTH, connectors.bluetoothVideo(), ControlClient(control))
            opened = true
            return result
        } finally {
            if (!opened) control.close()
        }
    }

    private fun openWifi(host: String): Link? {
        var video: Connection? = null
        return try {
            video = connectors.tcpVideo(host)
            Link(TransportKind.WIFI, video, ControlClient(connectors.tcpControl(host)))
        } catch (_: IOException) {
            video?.close()
            null
        }
    }

    private fun readWelcome(control: Connection): ControlMessage.Welcome {
        // Baca RFCOMM tidak punya batas waktu, jadi sambungan ditutup bila HP diam.
        val answered = CountDownLatch(1)
        thread(name = "foldcam-welcome", isDaemon = true) {
            if (!answered.await(welcomeTimeoutMs, TimeUnit.MILLISECONDS)) control.close()
        }
        val message =
            try {
                ControlCodec.readLine(control.input)?.let(ControlCodec::decode)
            } finally {
                answered.countDown()
            }
        return message as? ControlMessage.Welcome ?: throw IOException("HP tidak membalas")
    }
}
