package dev.wearcam.remote.transport

import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.protocol.ControlCodec
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.protocol.LineSigner
import dev.wearcam.remote.protocol.Side
import java.io.Closeable
import java.io.IOException

private const val WELCOME_TIMEOUT_MS = 5_000L

data class Link(
    val transport: TransportKind,
    /** Sambungan video dan kuncinya; gambar di dalamnya selalu terenkripsi. */
    val video: Secured,
    val control: ControlClient,
    /** Alamat Wi-Fi yang diumumkan HP, juga saat jalurnya Bluetooth. */
    val host: String? = null,
) : Closeable {
    override fun close() {
        video.connection.close()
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
    fun open(phone: PhoneId): Link {
        val secured = connectors.bluetoothControl(phone)
        val control = secured.connection
        val signer = LineSigner(secured.sessionKey, Side.WATCH)
        var opened = false
        try {
            val host = readWelcome(control, signer).host
            val link = host?.let { openWifi(phone, it) }
            if (link != null) {
                // Pesan Bluetooth bisa membekukan preview Wi-Fi, jadi kanal ini tidak dipakai lagi.
                control.close()
            }
            val result =
                link ?: Link(
                    TransportKind.BLUETOOTH,
                    connectors.bluetoothVideo(phone),
                    ControlClient(control, signer),
                    host,
                )
            opened = true
            return result
        } finally {
            if (!opened) control.close()
        }
    }

    internal fun openWifi(
        phone: PhoneId,
        host: String,
    ): Link? {
        var video: Secured? = null
        return try {
            video = connectors.tcpVideo(phone, host)
            val control = connectors.tcpControl(phone, host)
            val signer = LineSigner(control.sessionKey, Side.WATCH)
            Link(TransportKind.WIFI, video, ControlClient(control.connection, signer), host)
        } catch (_: IOException) {
            video?.connection?.close()
            null
        }
    }

    private fun readWelcome(
        control: Connection,
        signer: LineSigner,
    ): ControlMessage.Welcome {
        val line = control.withDeadline(welcomeTimeoutMs) { ControlCodec.readLine(control.input) }
        return line?.let(signer::verify) as? ControlMessage.Welcome ?: throw IOException("HP tidak membalas")
    }
}
