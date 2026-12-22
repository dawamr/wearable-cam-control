package dev.foldcam.remote.wear.spike

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
