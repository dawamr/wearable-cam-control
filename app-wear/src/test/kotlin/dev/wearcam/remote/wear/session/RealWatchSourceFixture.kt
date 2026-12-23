package dev.wearcam.remote.wear.session

import android.view.Surface
import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.protocol.CameraMode
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.transport.PhoneId
import dev.wearcam.remote.wear.ui.state.WatchAction
import dev.wearcam.remote.wear.ui.state.WatchUiState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import java.io.IOException

/** HP palsu dan sambungan palsu untuk tes [RealWatchSource]. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class RealWatchSourceFixture {
    protected class FakeLink(
        override val transport: TransportKind,
        override val host: String? = null,
        protected val log: MutableList<String> = mutableListOf(),
    ) : WatchLink {
        lateinit var events: WatchLink.Events
        val sent = mutableListOf<ControlMessage>()
        val commands get() = sent.filterNot { it is ControlMessage.Ping }
        var closed = false

        override fun start(events: WatchLink.Events) {
            this.events = events
            log += "$transport start"
        }

        override fun send(message: ControlMessage) {
            sent += message
        }

        override fun setSurface(surface: Surface?) {
            log += "$transport surface"
        }

        override fun close() {
            closed = true
            log += "$transport close"
        }
    }

    protected val links = mutableListOf<FakeLink>()
    protected var reachable = true

    /** Jawaban pembuka berikutnya; null berarti sambungan biasa. */
    protected var answer: (() -> WatchOpened)? = null

    /** Nilai lookForPairing tiap kali membuka. */
    protected val opens = mutableListOf<Boolean>()
    protected val phone = PhoneId("AA:BB", "Meizu", "w1", ByteArray(32))

    protected var transport = TransportKind.WIFI
    protected var host: String? = null
    protected val log = mutableListOf<String>()

    /** Jawaban uji Wi-Fi; default tidak bisa. */
    protected var upgrade: () -> FakeLink? = { null }
    protected val probes = mutableListOf<Pair<Long, String>>()

    /** Waktu virtual tiap kali membuka. */
    protected val openedAt = mutableListOf<Long>()

    protected fun TestScope.source(io: CoroutineDispatcher? = null): RealWatchSource {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var id = 0
        val open = { lookForPairing: Boolean ->
            opens += lookForPairing
            openedAt += testScheduler.currentTime
            if (!reachable) throw IOException("HP tidak menyala")
            answer?.invoke() ?: WatchOpened.Link(FakeLink(transport, host, log).also { links += it }, phone)
        }
        val probe = { _: PhoneId, address: String ->
            probes += testScheduler.currentTime to address
            upgrade()
        }
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        return RealWatchSource(scope, open, probe, io ?: dispatcher) { "id${id++}" }.also { it.resume() }
    }

    protected val RealWatchSource.view get() = (state.value as WatchUiState.Ready).view

    protected fun RealWatchSource.shoot() = dispatch(WatchAction.Shutter)

    protected fun says(message: ControlMessage) = links.last().events.message(message)

    protected fun camera(
        mode: CameraMode = CameraMode.PHOTO,
        recording: Int? = null,
    ) = ControlMessage.Camera(
        open = true,
        mode = mode,
        modes = listOf(CameraMode.PHOTO, CameraMode.VIDEO, CameraMode.PORTRAIT),
        lenses = listOf("0.5", "1", "2"),
        lens = "1",
        recordingSeconds = recording,
    )

    protected val RealWatchSource.lost get() = state.value as WatchUiState.Disconnected

    /** Majukan waktu sambil HP tetap terdengar. */
    protected fun TestScope.alive(millis: Long) {
        repeat((millis / 1_500).toInt()) {
            advanceTimeBy(1_500)
            links.last().events.message(ControlMessage.Ping(0))
        }
    }
}
