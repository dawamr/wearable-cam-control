package dev.foldcam.remote.wear.spike

import android.content.Context
import android.util.Log
import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.Endpoints
import dev.foldcam.remote.wear.BuildConfig
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/** Sambungan kontrol Bluetooth yang tetap terbuka; disambung ulang pada perintah berikutnya bila putus. */
class ShutterLink(
    private val context: Context,
    private val onStatus: (message: String, success: Boolean?) -> Unit,
) {
    private val executor = Executors.newSingleThreadExecutor()
    private var connection: Connection? = null

    fun connect() =
        executor.execute {
            try {
                open()
                onStatus("Kontrol siap", null)
            } catch (e: IOException) {
                fail(e)
            }
        }

    fun press() =
        executor.execute {
            try {
                val active = open()
                val id = UUID.randomUUID().toString()
                active.send(ControlMessage.Shutter(id))
                val reply = ControlCodec.readLine(active.input)?.let(ControlCodec::decode)
                when {
                    reply is ControlMessage.ShotOk && reply.id == id -> onStatus("Terpotret", true)
                    reply is ControlMessage.ShotFailed && reply.id == id -> onStatus("Gagal: ${reply.reason}", false)
                    else -> throw IOException("HP tidak membalas")
                }
            } catch (e: IOException) {
                fail(e)
            }
        }

    fun close() {
        connection?.close()
        executor.shutdownNow()
    }

    private fun open(): Connection =
        connection ?: connectBluetooth(context, Endpoints.CONTROL_UUID, BuildConfig.SPIKE_TOKEN).also { connection = it }

    private fun fail(e: IOException) {
        Log.w("FoldCamSpike", "Kontrol gagal", e)
        connection?.close()
        connection = null
        onStatus(e.message ?: "Bluetooth gagal", false)
    }
}
