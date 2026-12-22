package dev.foldcam.remote.wear.session

import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.wear.ui.state.FailReason
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

private const val REPLY_TIMEOUT_MS = 3_000L

/** Mengirim perintah shutter satu kali; tidak pernah diulang supaya tidak menjepret dua kali. */
internal class ShotSender(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val newId: () -> String,
    private val finished: (shot: Int, failure: FailReason?) -> Unit,
) {
    /** Perintah yang sedang ditunggu: ID kirim dan nomor jepretan di layar. */
    private var pending: Pair<String, Int>? = null

    /** [sendFailed] dipanggil dari [io]. */
    suspend fun send(
        link: WatchLink,
        shot: Int,
        sendFailed: () -> Unit,
    ) {
        val id = newId()
        pending = id to shot
        scope.launch(io) {
            try {
                link.send(ControlMessage.Shutter(id))
            } catch (_: IOException) {
                sendFailed()
            }
        }
        delay(REPLY_TIMEOUT_MS)
        result(id, FailReason.NO_REPLY)
    }

    fun result(
        id: String,
        failure: FailReason?,
    ) {
        val (waiting, shot) = pending ?: return
        if (waiting != id) return
        pending = null
        finished(shot, failure)
    }

    fun drop() {
        pending = null
    }
}
