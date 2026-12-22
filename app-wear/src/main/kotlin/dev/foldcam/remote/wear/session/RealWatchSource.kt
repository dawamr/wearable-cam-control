package dev.foldcam.remote.wear.session

import android.view.Surface
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.transport.VersionException
import dev.foldcam.remote.wear.ui.state.FailReason
import dev.foldcam.remote.wear.ui.state.LinkProblem
import dev.foldcam.remote.wear.ui.state.ShotFeedback
import dev.foldcam.remote.wear.ui.state.WatchAction
import dev.foldcam.remote.wear.ui.state.WatchSource
import dev.foldcam.remote.wear.ui.state.WatchUiState
import dev.foldcam.remote.wear.ui.state.blankViewfinder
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

private const val FEEDBACK_MS = 1_500L

/** HP mengirim status tiap 10 s; diam lebih lama dari ini berarti sambungan mati. */
private const val SILENCE_MS = 25_000L

/**
 * Keadaan jam yang berasal dari sambungan sungguhan. [scope] harus satu thread (main);
 * [open] memblokir dan dijalankan di [io].
 */
class RealWatchSource(
    private val scope: CoroutineScope,
    private val open: (lookForPairing: Boolean) -> WatchOpened,
    private val io: CoroutineDispatcher,
    newId: () -> String,
) : WatchSource {
    private val current =
        MutableStateFlow<WatchUiState>(WatchUiState.Connecting(blankViewfinder.transport, blankViewfinder))
    override val state: StateFlow<WatchUiState> = current
    private var link: WatchLink? = null
    private var surface: Surface? = null
    private var opening = false
    private val pairing = PairingStep(scope, io)
    private val shots =
        ShotSender(scope, io, newId) { shot, failure -> apply(WatchAction.ShotResult(shot, failure)) }

    init {
        scope.launch {
            current.map { (it as? WatchUiState.Ready)?.view?.shot }.distinctUntilChanged().collectLatest { shot ->
                when (shot) {
                    is ShotFeedback.Pending ->
                        link?.let { target ->
                            shots.send(target, shot.id) { scope.launch { events(target).lost() } }
                        }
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
        if (current.value is WatchUiState.Connecting) attempt(lookForPairing = true)
    }

    override fun dispatch(action: WatchAction) {
        apply(action)
        when (action) {
            WatchAction.Reconnect -> attempt(lookForPairing = true)
            WatchAction.ConfirmPairing ->
                pairing.confirm { stored ->
                    if (stored) {
                        apply(WatchAction.Paired)
                        attempt(lookForPairing = false)
                    } else {
                        apply(WatchAction.LinkLost)
                    }
                }
            WatchAction.CancelPairing -> pairing.cancel()
            else -> Unit
        }
    }

    fun setSurface(surface: Surface?) {
        this.surface = surface
        link?.setSurface(surface)
    }

    fun close() {
        shots.drop()
        link?.close()
        link = null
    }

    private fun attempt(lookForPairing: Boolean) {
        if (opening || pairing.active || link != null) return
        opening = true
        scope.launch {
            var opened: WatchOpened? = null
            var outdated = false
            try {
                withContext(io) {
                    try {
                        opened = open(lookForPairing)
                    } catch (_: VersionException) {
                        outdated = true
                    } catch (_: IOException) {
                        // HP tidak bisa dihubungi.
                    } catch (_: SecurityException) {
                        // Izin Bluetooth belum diberikan.
                    }
                }
                settle(opened, outdated)
            } finally {
                opening = false
                (opened as? WatchOpened.Link)?.link?.let { if (it !== link) it.close() }
            }
        }
    }

    private fun settle(
        opened: WatchOpened?,
        outdated: Boolean,
    ) {
        when (opened) {
            is WatchOpened.Link -> attach(opened.link)
            is WatchOpened.Offer -> {
                pairing.show(opened)
                apply(WatchAction.PairingOffered(opened.code))
            }
            WatchOpened.NotPaired -> apply(WatchAction.NotPaired)
            null ->
                apply(if (outdated) WatchAction.LinkEnded(LinkProblem.UPDATE_NEEDED) else WatchAction.LinkLost)
        }
    }

    private fun attach(next: WatchLink) {
        link = next
        apply(WatchAction.Connected(blankViewfinder.copy(transport = next.transport)))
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
            is ControlMessage.ShotOk -> shots.result(message.id, null)
            is ControlMessage.ShotFailed -> shots.result(message.id, message.reason.toFailReason())
            ControlMessage.Bye -> {
                close()
                apply(WatchAction.LinkEnded(LinkProblem.SESSION_ENDED))
            }
            else -> Unit
        }
    }

    private fun apply(action: WatchAction) = current.update { reduce(it, action) }
}

private fun String.toFailReason() =
    when (this) {
        "camera_not_foreground" -> FailReason.CAMERA_NOT_FOREGROUND
        "timeout" -> FailReason.NO_REPLY
        else -> FailReason.PRESS_FAILED
    }
