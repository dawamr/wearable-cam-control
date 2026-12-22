package dev.foldcam.remote.session

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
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
    private val token: String,
) : Closeable {
    private val open = mutableListOf<Closeable>()
    private var tcpVideo = false
    private val radio = mutableListOf<Closeable>()
    private var openBluetooth: () -> Unit = {}

    fun start(
        video: (VideoProfile, Connection) -> Unit,
        control: (Connection) -> Unit,
    ) {
        tcpVideo = tcp(Endpoints.VIDEO_TCP_PORT) { video(VideoProfile.WIFI, it) }
        tcp(Endpoints.CONTROL_TCP_PORT, control)
        openBluetooth = {
            bluetooth("FoldCam-video", Endpoints.VIDEO_UUID) { video(VideoProfile.BLUETOOTH, it) }
            bluetooth("FoldCam-control", Endpoints.CONTROL_UUID, control)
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
        serve: (Connection) -> Unit,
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
        open += serveOn(accept, serve) { socket.close() }
        return true
    }

    private fun bluetooth(
        name: String,
        uuid: UUID,
        serve: (Connection) -> Unit,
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
        radio += serveOn(accept, serve) { socket.close() }
    }

    private fun serveOn(
        accept: () -> Connection,
        serve: (Connection) -> Unit,
        closeSocket: () -> Unit,
    ): Closeable {
        val server = LinkServer(accept, token, serve).also { it.start() }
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
