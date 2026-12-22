package dev.foldcam.remote.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import dev.foldcam.remote.protocol.Channel
import dev.foldcam.remote.protocol.Endpoints
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue

private const val NETWORK_TIMEOUT_MS = 10_000
private const val CONNECT_TIMEOUT_MS = 5_000
private const val HANDSHAKE_TIMEOUT_MS = 5_000L
private const val VIDEO_RECEIVE_BUFFER = 65_536

/** HP yang sudah dipasangkan: alamat Bluetooth, nama, id jam ini di HP itu, dan kunci pasangan. */
class PhoneId(
    val address: String,
    val name: String,
    val watchId: String,
    val key: ByteArray,
)

/** Sambungan yang sudah lulus jabat tangan. */
class Secured(
    val connection: Connection,
    val sessionKey: ByteArray,
)

/** Semua fungsi memblokir, dan koneksi yang dikembalikan sudah lulus jabat tangan. */
interface Connectors {
    fun bluetoothControl(phone: PhoneId): Secured

    fun bluetoothVideo(phone: PhoneId): Secured

    fun tcpVideo(
        phone: PhoneId,
        host: String,
    ): Secured

    fun tcpControl(
        phone: PhoneId,
        host: String,
    ): Secured
}

/** Sisi jam: RFCOMM ke HP yang dipasangkan, TCP lewat jaringan Wi-Fi jam. */
class AndroidConnectors(
    private val context: Context,
) : Connectors {
    override fun bluetoothControl(phone: PhoneId) = bluetooth(phone, Endpoints.CONTROL_UUID, Channel.CONTROL)

    override fun bluetoothVideo(phone: PhoneId) = bluetooth(phone, Endpoints.VIDEO_UUID, Channel.VIDEO)

    override fun tcpVideo(
        phone: PhoneId,
        host: String,
    ) = greeted(tcp(host, Endpoints.VIDEO_TCP_PORT, VIDEO_RECEIVE_BUFFER), phone, Channel.VIDEO)

    override fun tcpControl(
        phone: PhoneId,
        host: String,
    ) = greeted(tcp(host, Endpoints.CONTROL_TCP_PORT, receiveBuffer = null), phone, Channel.CONTROL)

    @SuppressLint("MissingPermission")
    private fun bluetooth(
        phone: PhoneId,
        uuid: UUID,
        channel: Channel,
    ): Secured {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            throw IOException("Izin Bluetooth belum diberikan")
        }
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val socket = adapter.getRemoteDevice(phone.address).createRfcommSocketToServiceRecord(uuid)
        var connected = false
        try {
            socket.connect()
            connected = true
        } finally {
            if (!connected) socket.close()
        }
        val connection = Connection(socket.inputStream, socket.outputStream) { socket.close() }
        return greeted(connection, phone, channel)
    }

    // Wear OS biasanya menyalurkan jaringan lewat HP (Bluetooth), jadi Wi-Fi diminta secara eksplisit.
    private fun tcp(
        host: String,
        port: Int,
        receiveBuffer: Int?,
    ): Connection {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val result = LinkedBlockingQueue<List<Network>>()
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    result.offer(listOf(network))
                }

                override fun onUnavailable() {
                    result.offer(emptyList())
                }
            }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        manager.requestNetwork(request, callback, NETWORK_TIMEOUT_MS)
        var socket: Socket? = null

        fun release() {
            runCatching { socket?.close() }
            runCatching { manager.unregisterNetworkCallback(callback) }
        }

        var connected = false
        try {
            val network = result.take().firstOrNull() ?: throw IOException("Wi-Fi jam tidak tersedia")
            val opened = network.socketFactory.createSocket()
            socket = opened
            opened.tcpNoDelay = true
            receiveBuffer?.let { opened.receiveBufferSize = it }
            opened.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            val connection = Connection(opened.getInputStream(), opened.getOutputStream()) { release() }
            connected = true
            return connection
        } finally {
            if (!connected) release()
        }
    }

    /** Jabat tangan sebagai jam; koneksi ditutup bila gagal. */
    private fun greeted(
        connection: Connection,
        phone: PhoneId,
        channel: Channel,
    ): Secured {
        var accepted = false
        try {
            val sessionKey =
                connection.withDeadline(HANDSHAKE_TIMEOUT_MS) {
                    Handshake.client(connection, phone.watchId, channel, phone.key)
                }
            accepted = true
            return Secured(connection, sessionKey)
        } finally {
            if (!accepted) connection.close()
        }
    }
}

/** Mencoba tiap kandidat berurutan dan mengembalikan yang pertama tersambung. */
internal fun <T, R> firstReachable(
    candidates: List<T>,
    connect: (T) -> R,
): R {
    var failure: IOException? = null
    for (candidate in candidates) {
        try {
            return connect(candidate)
        } catch (e: IOException) {
            failure = e
        }
    }
    throw failure ?: IOException("HP belum dipasangkan lewat Bluetooth")
}
