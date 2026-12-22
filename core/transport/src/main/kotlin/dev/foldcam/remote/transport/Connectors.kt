package dev.foldcam.remote.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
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
    override fun bluetoothControl(phone: PhoneId) = greeted(socket(phone.address, Endpoints.CONTROL_UUID), phone, Channel.CONTROL)

    override fun bluetoothVideo(phone: PhoneId) = greeted(socket(phone.address, Endpoints.VIDEO_UUID), phone, Channel.VIDEO)

    override fun tcpVideo(
        phone: PhoneId,
        host: String,
    ) = greeted(tcp(host, Endpoints.VIDEO_TCP_PORT, VIDEO_RECEIVE_BUFFER), phone, Channel.VIDEO)

    override fun tcpControl(
        phone: PhoneId,
        host: String,
    ) = greeted(tcp(host, Endpoints.CONTROL_TCP_PORT, receiveBuffer = null), phone, Channel.CONTROL)

    /** HP yang dipasangkan lewat Bluetooth, sebagai kandidat kanal pairing FoldCam. */
    @SuppressLint("MissingPermission")
    fun pairingCandidates(): List<Pair<String, () -> Connection>> {
        if (!permitted()) return emptyList()
        val major = BluetoothClass.Device.Major.PHONE
        return adapter()
            .bondedDevices
            .filter { it.bluetoothClass?.majorDeviceClass in setOf(major, BluetoothClass.Device.Major.UNCATEGORIZED) }
            .sortedBy { it.bluetoothClass?.majorDeviceClass != major }
            .map { device -> device.address to { socket(device.address, Endpoints.PAIRING_UUID) } }
    }

    private fun permitted() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun adapter() = context.getSystemService(BluetoothManager::class.java).adapter

    @SuppressLint("MissingPermission")
    private fun socket(
        address: String,
        uuid: UUID,
    ): Connection {
        if (!permitted()) throw IOException("Izin Bluetooth belum diberikan")
        val socket = adapter().getRemoteDevice(address).createRfcommSocketToServiceRecord(uuid)
        var connected = false
        try {
            socket.connect()
            connected = true
        } finally {
            if (!connected) socket.close()
        }
        return Connection(socket.inputStream, socket.outputStream) { socket.close() }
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
