package dev.foldcam.remote.session

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dev.foldcam.remote.protocol.Auth
import dev.foldcam.remote.protocol.Endpoints
import dev.foldcam.remote.transport.Connection
import dev.foldcam.remote.transport.PairedWatch
import dev.foldcam.remote.transport.PairingHost
import java.io.Closeable
import java.io.IOException
import java.security.SecureRandom
import kotlin.concurrent.thread

private const val TAG = "FoldCam"
private const val CODES = 1_000_000
private const val CODE_DIGITS = 6
private const val LINGER_MS = 2_000L

/** Kode 6 digit yang dicocokkan pengguna di kedua layar. */
fun pairingCode(): String = SecureRandom().nextInt(CODES).toString().padStart(CODE_DIGITS, '0')

/** Dipanggil dari thread sambungan. */
interface PairingEvents {
    /** [code] milik permintaan ini saja. */
    fun found(
        watchName: String,
        code: String,
    )

    fun paired(watch: PairedWatch)

    fun lost()
}

/** Kanal pairing yang sedang terbuka. */
interface PairingDoor : Closeable {
    /** Pengguna menekan Pasangkan untuk permintaan yang menampilkan [code]. */
    fun confirm(code: String)
}

/**
 * Menerima permintaan pairing selama layar pairing tampil; permintaan terbaru menggantikan yang lama.
 * Tiap permintaan punya kode sendiri, jadi kode yang cocok di kedua layar menunjuk satu jam.
 */
class PairingListener(
    private val accept: () -> Connection,
    private val closeServer: () -> Unit,
    private val phoneName: String,
    private val events: PairingEvents,
    private val newKey: () -> ByteArray = Auth::newKey,
    private val newCode: () -> String = ::pairingCode,
) : PairingDoor {
    private class Request(
        val connection: Connection,
        val host: PairingHost,
        val code: String,
    )

    private val lock = Any()
    private val open = mutableSetOf<Connection>()
    private var pending: Request? = null
    private var closed = false

    fun start() {
        thread(name = "foldcam-pairing", isDaemon = true) {
            while (true) {
                val connection =
                    try {
                        accept()
                    } catch (_: IOException) {
                        break
                    }
                thread(name = "foldcam-pairing-client", isDaemon = true) { greet(connection) }
            }
        }
    }

    private fun greet(connection: Connection) {
        synchronized(lock) {
            if (closed) return connection.close()
            open += connection
        }
        try {
            val code = newCode()
            val host = PairingHost(connection, code, phoneName, newKey)
            val name = host.awaitRequest()
            synchronized(lock) {
                if (closed) return
                pending?.connection?.close()
                pending = Request(connection, host, code)
                // Di dalam kunci, supaya urutan kabar sama dengan urutan penggantian.
                events.found(name, code)
            }
        } catch (_: IOException) {
            connection.close()
        }
    }

    override fun confirm(code: String) {
        val request = synchronized(lock) { pending?.takeIf { it.code == code } } ?: return
        thread(name = "foldcam-pairing-confirm", isDaemon = true) {
            val watch =
                try {
                    request.host.confirm()
                } catch (_: IOException) {
                    request.connection.close()
                    if (synchronized(lock) { pending === request }) events.lost()
                    return@thread
                }
            synchronized(lock) {
                if (pending === request) pending = null
                open -= request.connection
            }
            events.paired(watch)
            // Jam yang menutup duluan; menutup langsung bisa memotong PairDone di RFCOMM.
            Thread.sleep(LINGER_MS)
            request.connection.close()
        }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            pending = null
            open.forEach { it.close() }
            open.clear()
        }
        runCatching { closeServer() }
    }
}

/** Kanal pairing Bluetooth; null bila Bluetooth mati atau belum diizinkan. */
@SuppressLint("MissingPermission")
fun bluetoothPairing(
    context: Context,
    events: PairingEvents,
): PairingDoor? {
    val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    val allowed = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    val server =
        try {
            if (allowed && adapter.isEnabled) {
                adapter.listenUsingRfcommWithServiceRecord("FoldCam-pairing", Endpoints.PAIRING_UUID)
            } else {
                null
            }
        } catch (e: IOException) {
            Log.e(TAG, "Kanal pairing tidak bisa dibuka", e)
            null
        }
    return server?.let {
        val accept = {
            val client = it.accept()
            Connection(client.inputStream, client.outputStream) { client.close() }
        }
        PairingListener(accept, it::close, Build.MODEL, events).also(PairingListener::start)
    }
}
