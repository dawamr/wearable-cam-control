package dev.foldcam.remote.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.Endpoints
import dev.foldcam.remote.protocol.PROTOCOL_VERSION
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue

private const val NETWORK_TIMEOUT_MS = 10_000
private const val CONNECT_TIMEOUT_MS = 5_000
private const val VIDEO_RECEIVE_BUFFER = 65_536

/** Semua fungsi memblokir, dan koneksi yang dikembalikan sudah mengirim hello. */
interface Connectors {
    fun bluetoothControl(): Connection

    fun bluetoothVideo(): Connection

    fun tcpVideo(host: String): Connection

    fun tcpControl(host: String): Connection
}

/** Sisi jam: RFCOMM ke HP yang dipasangkan, TCP lewat jaringan Wi-Fi jam. */
class AndroidConnectors(
    private val context: Context,
    private val token: String,
) : Connectors {
    // Video harus ke HP yang sama dengan yang menjawab kanal kontrol.
    @Volatile
    private var lastPhone: String? = null

    override fun bluetoothControl() = bluetooth(Endpoints.CONTROL_UUID)

    override fun bluetoothVideo() = bluetooth(Endpoints.VIDEO_UUID)

    override fun tcpVideo(host: String) = tcp(host, Endpoints.VIDEO_TCP_PORT, VIDEO_RECEIVE_BUFFER)

    override fun tcpControl(host: String) = tcp(host, Endpoints.CONTROL_TCP_PORT, receiveBuffer = null)

    @SuppressLint("MissingPermission")
    private fun bluetooth(uuid: UUID): Connection {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            throw IOException("Izin Bluetooth belum diberikan")
        }
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        // Jam bisa dipasangkan dengan lebih dari satu HP; pakai yang menjawab layanan FoldCam.
        val major = BluetoothClass.Device.Major.PHONE
        val candidates =
            adapter.bondedDevices
                .filter {
                    it.bluetoothClass?.majorDeviceClass in setOf(major, BluetoothClass.Device.Major.UNCATEGORIZED)
                }.sortedWith(
                    compareBy<BluetoothDevice> { it.address != lastPhone }
                        .thenBy { it.bluetoothClass?.majorDeviceClass != major },
                )
        return firstReachable(candidates) { phone ->
            val socket = phone.createRfcommSocketToServiceRecord(uuid)
            try {
                socket.connect()
                greeted(Connection(socket.inputStream, socket.outputStream) { socket.close() })
                    .also { lastPhone = phone.address }
            } catch (e: IOException) {
                socket.close()
                throw e
            }
        }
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
            val connection = greeted(Connection(opened.getInputStream(), opened.getOutputStream()) { release() })
            connected = true
            return connection
        } finally {
            if (!connected) release()
        }
    }

    /** Mengirim hello; koneksi ditutup bila gagal. */
    private fun greeted(connection: Connection): Connection {
        var sent = false
        try {
            ControlClient(connection).send(ControlMessage.Hello(PROTOCOL_VERSION, token))
            sent = true
            return connection
        } finally {
            if (!sent) connection.close()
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
