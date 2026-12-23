package dev.wearcam.remote.wear.session

import android.view.Surface
import dev.wearcam.remote.protocol.CameraMode
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.protocol.FailureReason
import dev.wearcam.remote.transport.PhoneId
import dev.wearcam.remote.wear.ui.state.CameraRequest
import dev.wearcam.remote.wear.ui.state.CaptureMode
import dev.wearcam.remote.wear.ui.state.FailReason
import dev.wearcam.remote.wear.ui.state.LinkProblem
import dev.wearcam.remote.wear.ui.state.ShotFeedback
import dev.wearcam.remote.wear.ui.state.WatchAction
import dev.wearcam.remote.wear.ui.state.WatchSource
import dev.wearcam.remote.wear.ui.state.WatchUiState
import dev.wearcam.remote.wear.ui.state.blankViewfinder
import dev.wearcam.remote.wear.ui.state.reduce
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val FEEDBACK_MS = 1_500L
private const val TICK_MS = 1_000L

/**
 * Keadaan jam yang berasal dari sambungan sungguhan. [scope] harus satu thread (main);
 * [open] dan [upgrade] memblokir dan dijalankan di [io].
 */
class RealWatchSource(
    private val scope: CoroutineScope,
    open: (lookForPairing: Boolean) -> WatchOpened,
    upgrade: (PhoneId, String) -> WatchLink?,
    private val io: CoroutineDispatcher,
    newId: () -> String,
) : WatchSource {
    private val current =
        MutableStateFlow<WatchUiState>(WatchUiState.Connecting(blankViewfinder.transport, blankViewfinder))
    override val state: StateFlow<WatchUiState> = current
    private var live: Live? = null
    private var surface: Surface? = null
    private val opener = Opener(scope, io, open, ::settle)
    private val pairing =
        PairingStep(scope, io) {
            // Tawaran batal atau gagal: kembali ke HP yang sudah dipasangkan, tanpa mencari tawaran lagi.
            apply(WatchAction.Reconnect)
            opener.attempt(lookForPairing = false)
        }
    private val probe =
        WifiProbe(scope, io, upgrade, { (current.value as? WatchUiState.Ready)?.view?.shot is ShotFeedback.Pending }, ::attach)
    private val retry =
        Retry(scope, { opener.attempt(lookForPairing = false) }) { apply(WatchAction.Retrying(it)) }
    private val shots =
        ShotSender(scope, io, newId) { shot, failure -> apply(WatchAction.ShotResult(shot, failure)) }

    init {
        scope.launch {
            current.map { (it as? WatchUiState.Ready)?.view?.shot }.distinctUntilChanged().collectLatest { shot ->
                when (shot) {
                    is ShotFeedback.Pending ->
                        live?.let { target ->
                            shots.send(target.link, shot.id, shot.request::command) {
                                scope.launch { ended(target, LinkProblem.LINK_LOST) }
                            }
                        }
                    null -> Unit
                    else -> {
                        delay(FEEDBACK_MS)
                        apply(WatchAction.ClearShot)
                    }
                }
            }
        }
        // Hanya hitung mundur yang berdetak di jam; durasi rekaman datang dari HP.
        scope.launch {
            current.map { (it as? WatchUiState.Ready)?.view?.countdown }.distinctUntilChanged().collectLatest { left ->
                if (left != null) {
                    delay(TICK_MS)
                    apply(WatchAction.Tick)
                }
            }
        }
    }

    /** Aplikasi terlihat lagi (atau baru dibuka): langsung mencoba. Aman dipanggil berulang. */
    fun resume() {
        if (live != null || pairing.active) return
        retry.reset()
        apply(WatchAction.Reconnect)
        opener.attempt(lookForPairing = true)
    }

    /** Aplikasi ditinggalkan: tutup sambungan supaya HP berhenti meng-encode, dan jangan mencoba. */
    fun pause() {
        opener.abandon()
        retry.reset()
        pairing.cancel()
        close()
        apply(WatchAction.Suspended)
    }

    override fun dispatch(action: WatchAction) {
        apply(action)
        when (action) {
            WatchAction.Reconnect -> {
                retry.reset()
                opener.attempt(lookForPairing = true)
            }
            WatchAction.ConfirmPairing ->
                pairing.confirm { stored ->
                    if (stored) {
                        apply(WatchAction.Paired)
                        opener.attempt(lookForPairing = false)
                    } else {
                        apply(WatchAction.LinkLost)
                    }
                }
            WatchAction.CancelPairing -> pairing.decline()
            else -> Unit
        }
    }

    fun setSurface(surface: Surface?) {
        this.surface = surface
        live?.link?.setSurface(surface)
    }

    fun close() {
        shots.drop()
        live?.close()
        live = null
    }

    private fun settle(
        opened: WatchOpened?,
        outdated: Boolean,
    ) {
        when (opened) {
            is WatchOpened.Link -> {
                retry.reset()
                attach(opened.link, opened.phone)
            }
            is WatchOpened.Offer -> {
                retry.reset()
                pairing.show(opened)
                apply(WatchAction.PairingOffered(opened.code))
            }
            WatchOpened.NotPaired -> {
                apply(WatchAction.NotPaired)
                retry.again()
            }
            null ->
                if (outdated) {
                    retry.reset()
                    apply(WatchAction.LinkEnded(LinkProblem.UPDATE_NEEDED))
                } else {
                    apply(WatchAction.LinkLost)
                    retry.again()
                }
        }
    }

    /** Sambungan baru, atau pengganti yang lebih baik selagi yang lama masih tampil. */
    private fun attach(
        link: WatchLink,
        phone: PhoneId,
    ) {
        val old = live
        // Satu Surface hanya untuk satu decoder, jadi yang lama dilepas dulu.
        old?.link?.setSurface(null)
        val next = Live(link, phone, scope, io, { ended(it, LinkProblem.LINK_LOST) }, probe)
        live = next
        apply(
            if (old == null) {
                WatchAction.Connected(blankViewfinder.copy(transport = link.transport))
            } else {
                WatchAction.Stats(transport = link.transport)
            },
        )
        link.setSurface(surface)
        link.start(Listener(next))
        old?.close()
    }

    private fun ended(
        source: Live,
        problem: LinkProblem,
    ) {
        if (live !== source) return
        close()
        apply(if (problem == LinkProblem.LINK_LOST) WatchAction.LinkLost else WatchAction.LinkEnded(problem))
        retry.again(sessionEnded = problem == LinkProblem.SESSION_ENDED)
    }

    private fun receive(
        source: Live,
        message: ControlMessage,
    ) {
        source.heard()
        when (message) {
            is ControlMessage.Status -> {
                source.host = message.host
                apply(WatchAction.Stats(phoneBattery = message.batteryPercent))
            }
            is ControlMessage.Camera -> apply(WatchAction.CameraRead(message))
            is ControlMessage.CommandOk -> shots.result(message.id, null)
            is ControlMessage.CommandFailed -> shots.result(message.id, message.reason.toFailReason())
            ControlMessage.Bye -> ended(source, LinkProblem.SESSION_ENDED)
            else -> Unit
        }
    }

    private fun apply(action: WatchAction) = current.update { reduce(it, action) }

    private inner class Listener(
        private val source: Live,
    ) : WatchLink.Events {
        /** Kabar dari sambungan lama diabaikan. */
        private fun onMain(block: () -> Unit) {
            scope.launch { if (live === source) block() }
        }

        override fun message(message: ControlMessage) = onMain { receive(source, message) }

        override fun fps(value: Int) = onMain { apply(WatchAction.Stats(fps = value)) }

        override fun lost() = onMain { ended(source, LinkProblem.LINK_LOST) }

        override fun videoLost() =
            onMain {
                if (source.probing) source.videoLost = true else ended(source, LinkProblem.LINK_LOST)
            }
    }
}

private fun CameraRequest.command(id: String): ControlMessage.Command =
    when (this) {
        CameraRequest.Photo -> ControlMessage.Shutter(id)
        is CameraRequest.Record -> ControlMessage.Record(id, on)
        is CameraRequest.Mode -> ControlMessage.SetMode(id, mode.toProtocol())
        is CameraRequest.Lens -> ControlMessage.SetLens(id, lens.removeSuffix("×"))
    }

private fun CaptureMode.toProtocol() =
    when (this) {
        CaptureMode.PHOTO -> CameraMode.PHOTO
        CaptureMode.VIDEO -> CameraMode.VIDEO
        CaptureMode.PORTRAIT -> CameraMode.PORTRAIT
        CaptureMode.OTHER -> CameraMode.OTHER
    }

private fun String.toFailReason() =
    when (this) {
        FailureReason.CAMERA_NOT_FOREGROUND -> FailReason.CAMERA_NOT_FOREGROUND
        FailureReason.TIMEOUT -> FailReason.NO_REPLY
        FailureReason.ACCESSIBILITY_OFF -> FailReason.SERVICE_OFF
        FailureReason.CALIBRATING -> FailReason.CALIBRATING
        FailureReason.COVERED -> FailReason.COVERED
        FailureReason.LENS_HIDDEN -> FailReason.LENS_HIDDEN
        FailureReason.WRONG_MODE, FailureReason.NOT_CONFIRMED, FailureReason.NOT_FOUND -> FailReason.NOT_CHANGED
        else -> FailReason.PRESS_FAILED
    }
