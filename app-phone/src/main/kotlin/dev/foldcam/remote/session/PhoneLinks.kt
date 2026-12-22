package dev.foldcam.remote.session

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import dev.foldcam.remote.protocol.Channel
import dev.foldcam.remote.protocol.Endpoints
import dev.foldcam.remote.protocol.VideoProfile
import dev.foldcam.remote.transport.Connection
import dev.foldcam.remote.transport.LinkServer
import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.UUID

private const val TAG = "FoldCam"
private const val SEND_BUFFER = 65_536
private const val HELLO_TIMEOUT_MS = 5_000

/** Empat pintu masuk jam: video dan kontrol, masing-masing TCP dan RFCOMM. */
internal class PhoneLinks(
    private val context: Context,
    private val keyFor: (watchId: String) -> ByteArray?,
) : Closeable {
    private val open = mutableListOf<Closeable>()
    private var tcpVideo = false
    private val radio = mutableListOf<Closeable>()
    private var openBluetooth: () -> Unit = {}

    fun start(
        video: (VideoProfile, Connection) -> Unit,
        control: (Connection, sessionKey: ByteArray) -> Unit,
    ) {
        tcpVideo = tcp(Endpoints.VIDEO_TCP_PORT, Channel.VIDEO) { connection, _ -> video(VideoProfile.WIFI, connection) }
        tcp(Endpoints.CONTROL_TCP_PORT, Channel.CONTROL, control)
        openBluetooth = {
            bluetooth("FoldCam-video", Endpoints.VIDEO_UUID, Channel.VIDEO) { connection, _ ->
                video(VideoProfile.BLUETOOTH, connection)
            }
            bluetooth("FoldCam-control", Endpoints.CONTROL_UUID, Channel.CONTROL, control)
        }
        openBluetooth()
    }

    /** Dipanggil saat Bluetooth menyala lagi. */
    fun restartBluetooth() {
        radio.closeAll()
        openBluetooth()
    }

    /** Alamat yang diberikan ke jam; null berarti hanya Bluetooth. */
    fun wifiHost(): String? =
        if (!tcpVideo) {
            null
        } else {
            NetworkInterface
                .getNetworkInterfaces()
                .asSequence()
                .filter { it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.asSequence() }
                .firstOrNull { it is Inet4Address }
                ?.hostAddress
        }

    private fun tcp(
        port: Int,
        channel: Channel,
        serve: (Connection, ByteArray) -> Unit,
    ): Boolean {
        val socket =
            try {
                ServerSocket(port)
            } catch (e: IOException) {
                Log.e(TAG, "Port $port tidak bisa dibuka", e)
                return false
            }
        val accept = {
            val client = socket.accept()
            client.tcpNoDelay = true
            client.sendBufferSize = SEND_BUFFER
            // Klien tanpa hello diputus; sesudah hello sah batasnya dicabut.
            client.soTimeout = HELLO_TIMEOUT_MS
            Connection(client.getInputStream(), client.getOutputStream(), { client.soTimeout = 0 }) { client.close() }
        }
        open += serveOn(accept, channel, serve) { socket.close() }
        return true
    }

    private fun bluetooth(
        name: String,
        uuid: UUID,
        channel: Channel,
        serve: (Connection, ByteArray) -> Unit,
    ) {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val socket =
            try {
                adapter.listenUsingRfcommWithServiceRecord(name, uuid)
            } catch (e: IOException) {
                // Bluetooth mati: Wi-Fi saja tidak cukup karena jam memulai lewat Bluetooth.
                Log.e(TAG, "Bluetooth $name tidak bisa dibuka", e)
                return
            }
        val accept = {
            val client = socket.accept()
            Connection(client.inputStream, client.outputStream) { client.close() }
        }
        radio += serveOn(accept, channel, serve) { socket.close() }
    }

    private fun serveOn(
        accept: () -> Connection,
        channel: Channel,
        serve: (Connection, ByteArray) -> Unit,
        closeSocket: () -> Unit,
    ): Closeable {
        val server = LinkServer(accept, keyFor, channel, serve).also { it.start() }
        return Closeable {
            server.stop()
            closeSocket()
        }
    }

    private fun MutableList<Closeable>.closeAll() {
        forEach { runCatching { it.close() } }
        clear()
    }

    override fun close() {
        open.closeAll()
        radio.closeAll()
    }
}
