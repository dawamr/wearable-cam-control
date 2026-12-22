package dev.foldcam.remote.wear.spike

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
import android.util.Log
import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.Endpoints
import dev.foldcam.remote.protocol.PROTOCOL_VERSION
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue

class Connection(
    val input: InputStream,
    val output: OutputStream,
    private val closer: () -> Unit,
) : Closeable {
    override fun close() {
        runCatching { closer() }
    }

    fun send(message: ControlMessage) {
        output.write((ControlCodec.encode(message) + "\n").toByteArray())
        output.flush()
    }
}

/** RFCOMM ke HP yang sudah dipasangkan. Memblokir; koneksi yang dikembalikan sudah mengirim hello. */
@SuppressLint("MissingPermission")
fun connectBluetooth(
    context: Context,
    uuid: UUID,
    token: String,
): Connection {
    if (Build.VERSION.SDK_INT >= 31 &&
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
    ) {
        throw IOException("Izin Bluetooth belum diberikan")
    }
    val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    // Jam bisa dipasangkan dengan lebih dari satu HP; pakai yang menjawab layanan FoldCam.
    val major = BluetoothClass.Device.Major.PHONE
    val candidates =
        adapter.bondedDevices
            .filter { it.bluetoothClass?.majorDeviceClass in setOf(major, BluetoothClass.Device.Major.UNCATEGORIZED) }
            .sortedBy { it.bluetoothClass?.majorDeviceClass != major }
    return firstReachable(candidates) { phone ->
        val socket = phone.createRfcommSocketToServiceRecord(uuid)
        try {
            socket.connect()
            val connection = Connection(socket.inputStream, socket.outputStream) { socket.close() }
            connection.send(ControlMessage.Hello(PROTOCOL_VERSION, token))
            connection
        } catch (e: IOException) {
            socket.close()
            throw e
        }
    }
}

/**
 * Wear OS biasanya menyalurkan jaringan lewat HP (Bluetooth), jadi Wi-Fi diminta secara eksplisit.
 * Memblokir; panggil dari thread latar. Koneksi yang dikembalikan sudah mengirim hello.
 */
fun connectWifi(
    context: Context,
    host: String,
    token: String,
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
    manager.requestNetwork(request, callback, 15_000)
    try {
        val network = result.take().firstOrNull() ?: throw IOException("Wi-Fi jam tidak tersedia")
        Log.i("FoldCamSpike", "Memakai interface ${manager.getLinkProperties(network)?.interfaceName}")
        val socket = network.socketFactory.createSocket()
        socket.tcpNoDelay = true
        socket.receiveBufferSize = 65_536
        socket.connect(InetSocketAddress(host, Endpoints.VIDEO_TCP_PORT), 5_000)
        val connection =
            Connection(socket.getInputStream(), socket.getOutputStream()) {
                socket.close()
                manager.unregisterNetworkCallback(callback)
            }
        connection.send(ControlMessage.Hello(PROTOCOL_VERSION, token))
        return connection
    } catch (e: Exception) {
        runCatching { manager.unregisterNetworkCallback(callback) }
        throw e
    }
}

/** Mencoba tiap kandidat berurutan dan mengembalikan yang pertama tersambung. */
fun <T, R> firstReachable(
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
