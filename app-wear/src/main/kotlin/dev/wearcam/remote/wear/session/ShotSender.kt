package dev.wearcam.remote.wear.session

import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.wear.ui.state.FailReason
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** Di atas batas konfirmasi HP (2,5 detik) ditambah jalan pergi-pulang. */
private const val REPLY_TIMEOUT_MS = 4_000L

/** Mengirim satu perintah kamera satu kali; tidak pernah diulang supaya tidak menjepret dua kali. */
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
        command: (id: String) -> ControlMessage.Command,
        sendFailed: () -> Unit,
    ) {
        val id = newId()
        pending = id to shot
        scope.launch(io) {
            try {
                link.send(command(id))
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
