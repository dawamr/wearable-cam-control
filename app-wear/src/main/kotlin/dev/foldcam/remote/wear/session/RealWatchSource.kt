package dev.foldcam.remote.wear.session

import android.view.Surface
import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.wear.ui.state.CaptureMode
import dev.foldcam.remote.wear.ui.state.FailReason
import dev.foldcam.remote.wear.ui.state.ShotFeedback
import dev.foldcam.remote.wear.ui.state.Viewfinder
import dev.foldcam.remote.wear.ui.state.WatchAction
import dev.foldcam.remote.wear.ui.state.WatchSource
import dev.foldcam.remote.wear.ui.state.WatchUiState
import dev.foldcam.remote.wear.ui.state.reduce
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val REPLY_TIMEOUT_MS = 3_000L
private const val FEEDBACK_MS = 1_500L

/** HP mengirim status tiap 10 s; diam lebih lama dari ini berarti sambungan mati. */
private const val SILENCE_MS = 25_000L

private val blank =
    Viewfinder(
        transport = TransportKind.BLUETOOTH,
        fps = 0,
        phoneBattery = 0,
        mode = CaptureMode.PHOTO,
        modes = listOf(CaptureMode.PHOTO),
        lens = "",
        lenses = emptyList(),
        features = emptySet(),
    )

/**
 * Keadaan jam yang berasal dari sambungan sungguhan. [scope] harus satu thread (main);
 * [open] memblokir dan dijalankan di [io].
 */
class RealWatchSource(
    private val scope: CoroutineScope,
    private val open: () -> WatchLink,
    private val io: CoroutineDispatcher,
    private val newId: () -> String,
) : WatchSource {
    private val current = MutableStateFlow<WatchUiState>(WatchUiState.Connecting(blank.transport, blank))
    override val state: StateFlow<WatchUiState> = current
    private var link: WatchLink? = null
    private var surface: Surface? = null
    private var opening = false

    /** Perintah yang sedang ditunggu: ID kirim dan nomor jepretan di layar. */
    private var pending: Pair<String, Int>? = null

    init {
        scope.launch {
            current.map { (it as? WatchUiState.Ready)?.view?.shot }.distinctUntilChanged().collectLatest { shot ->
                when (shot) {
                    is ShotFeedback.Pending -> send(shot.id)
                    null -> Unit
                    else -> {
                        delay(FEEDBACK_MS)
                        apply(WatchAction.ClearShot)
                    }
                }
            }
        }
    }

    /** Membuka sambungan bila sedang menunggu satu. Aman dipanggil berulang. */
    fun connect() {
        if (opening || current.value !is WatchUiState.Connecting) return
        opening = true
        scope.launch {
            var opened: WatchLink? = null
            try {
                withContext(io) {
                    opened =
                        try {
                            open()
                        } catch (_: IOException) {
                            null
                        } catch (_: SecurityException) {
                            null
                        }
                }
                opened?.let(::attach) ?: apply(WatchAction.LinkLost)
            } finally {
                opening = false
                if (opened !== link) opened?.close()
            }
        }
    }

    override fun dispatch(action: WatchAction) {
        apply(action)
        if (action == WatchAction.Reconnect) connect()
    }

    fun setSurface(surface: Surface?) {
        this.surface = surface
        link?.setSurface(surface)
    }

    fun close() {
        pending = null
        link?.close()
        link = null
    }

    private fun attach(next: WatchLink) {
        link = next
        apply(WatchAction.Connected(blank.copy(transport = next.transport)))
        next.setSurface(surface)
        next.start(events(next))
    }

    private fun events(source: WatchLink) =
        object : WatchLink.Events {
            /** Kabar dari sambungan lama diabaikan. */
            private fun onMain(block: () -> Unit) {
                scope.launch { if (link === source) block() }
            }

            private var silence: Job? = null

            init {
                heard()
            }

            private fun heard() {
                silence?.cancel()
                silence =
                    scope.launch {
                        delay(SILENCE_MS)
                        lost()
                    }
            }

            override fun message(message: ControlMessage) =
                onMain {
                    heard()
                    receive(message)
                }

            override fun fps(value: Int) = onMain { apply(WatchAction.Stats(fps = value)) }

            override fun lost() =
                onMain {
                    close()
                    apply(WatchAction.LinkLost)
                }
        }

    private fun receive(message: ControlMessage) {
        when (message) {
            is ControlMessage.Status -> apply(WatchAction.Stats(phoneBattery = message.batteryPercent))
            is ControlMessage.ShotOk -> result(message.id, null)
            is ControlMessage.ShotFailed -> result(message.id, message.reason.toFailReason())
            else -> Unit
        }
    }

    /** Satu kali kirim; tidak pernah diulang supaya tidak menjepret dua kali. */
    private suspend fun send(shot: Int) {
        val target = link ?: return
        val id = newId()
        pending = id to shot
        scope.launch(io) {
            try {
                target.send(ControlMessage.Shutter(id))
            } catch (_: IOException) {
                events(target).lost()
            }
        }
        delay(REPLY_TIMEOUT_MS)
        result(id, FailReason.NO_REPLY)
    }

    private fun result(
        id: String,
        failure: FailReason?,
    ) {
        val (waiting, shot) = pending ?: return
        if (waiting != id) return
        pending = null
        apply(WatchAction.ShotResult(shot, failure))
    }

    private fun apply(action: WatchAction) = current.update { reduce(it, action) }
}

private fun String.toFailReason() =
    when (this) {
        "camera_not_foreground" -> FailReason.CAMERA_NOT_FOREGROUND
        "timeout" -> FailReason.NO_REPLY
        else -> FailReason.PRESS_FAILED
    }
