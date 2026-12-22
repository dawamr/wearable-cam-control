package dev.foldcam.remote.wear.session

import android.view.Surface
import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.transport.PhoneId
import dev.foldcam.remote.transport.VersionException
import dev.foldcam.remote.wear.ui.state.FailReason
import dev.foldcam.remote.wear.ui.state.LinkProblem
import dev.foldcam.remote.wear.ui.state.ShotFeedback
import dev.foldcam.remote.wear.ui.state.WatchAction
import dev.foldcam.remote.wear.ui.state.WatchUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RealWatchSourceTest {
    private class FakeLink(
        override val transport: TransportKind,
    ) : WatchLink {
        lateinit var events: WatchLink.Events
        val sent = mutableListOf<ControlMessage>()
        var closed = false

        override fun start(events: WatchLink.Events) {
            this.events = events
        }

        override fun send(message: ControlMessage) {
            sent += message
        }

        override fun setSurface(surface: Surface?) = Unit

        override fun close() {
            closed = true
        }
    }

    private val links = mutableListOf<FakeLink>()
    private var reachable = true

    /** Jawaban pembuka berikutnya; null berarti sambungan biasa. */
    private var answer: (() -> WatchOpened)? = null

    /** Nilai lookForPairing tiap kali membuka. */
    private val opens = mutableListOf<Boolean>()
    private val phone = PhoneId("AA:BB", "Meizu", "w1", ByteArray(32))

    private fun TestScope.source(): RealWatchSource {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var id = 0
        val open = { lookForPairing: Boolean ->
            opens += lookForPairing
            if (!reachable) throw IOException("HP tidak menyala")
            answer?.invoke() ?: WatchOpened.Link(FakeLink(TransportKind.WIFI).also { links += it }, phone)
        }
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        return RealWatchSource(scope, open, dispatcher) { "id${id++}" }.also { it.connect() }
    }

    private val RealWatchSource.view get() = (state.value as WatchUiState.Ready).view

    private fun RealWatchSource.shoot() = dispatch(WatchAction.Shutter)

    @Test
    fun connectsAndShowsReportedTransport() =
        runTest {
            val source = source()
            assertEquals(TransportKind.WIFI, source.view.transport)
            assertTrue(source.view.features.isEmpty())

            links.single().events.fps(24)
            links.single().events.message(ControlMessage.Status(81))
            runCurrent()

            assertEquals(24, source.view.fps)
            assertEquals(81, source.view.phoneBattery)
        }

    @Test
    fun failedConnectBecomesDisconnected() =
        runTest {
            reachable = false

            val state = source().state.value

            assertEquals(LinkProblem.CONNECT_FAILED, (state as WatchUiState.Disconnected).problem)
        }

    @Test
    fun shutterSendsOneCommandAndShowsItsResult() =
        runTest {
            val source = source()

            source.shoot()
            source.shoot()
            assertEquals(listOf(ControlMessage.Shutter("id0")), links.single().sent)

            links.single().events.message(ControlMessage.ShotOk("id0"))
            assertEquals(ShotFeedback.Taken(1), source.view.shot)

            advanceTimeBy(2_000)
            source.shoot()
            links.single().events.message(ControlMessage.ShotFailed("id1", "camera_not_foreground"))
            assertEquals(ShotFeedback.Failed(2, FailReason.CAMERA_NOT_FOREGROUND), source.view.shot)
        }

    @Test
    fun noReplyWithinThreeSecondsIsAFailure() =
        runTest {
            val source = source()

            source.shoot()
            advanceTimeBy(2_900)
            assertEquals(ShotFeedback.Pending(1), source.view.shot)
            advanceTimeBy(200)

            assertEquals(ShotFeedback.Failed(1, FailReason.NO_REPLY), source.view.shot)
        }

    @Test
    fun linkLossWhilePendingDoesNotResend() =
        runTest {
            val source = source()
            source.shoot()

            links.single().events.lost()
            assertTrue((source.state.value as WatchUiState.Disconnected).shotUnconfirmed)
            source.dispatch(WatchAction.Reconnect)
            advanceTimeBy(5_000)

            assertEquals(listOf(ControlMessage.Shutter("id0")), links.first().sent)
            assertTrue(links.last().sent.isEmpty())
            assertEquals(null, source.view.shot)
        }

    @Test
    fun reconnectOpensANewLink() =
        runTest {
            val source = source()
            val first = links.single()
            first.events.lost()
            assertEquals(LinkProblem.LINK_LOST, (source.state.value as WatchUiState.Disconnected).problem)
            assertTrue(first.closed)

            source.dispatch(WatchAction.Reconnect)

            assertEquals(2, links.size)
            assertTrue(source.state.value is WatchUiState.Ready)
            first.events.lost()
            assertTrue(source.state.value is WatchUiState.Ready)
        }

    @Test
    fun gesturesForUnbuiltFeaturesDoNothing() =
        runTest {
            val source = source()
            val before = source.view

            listOf(WatchAction.NextLens, WatchAction.NextMode, WatchAction.PreviousMode, WatchAction.CycleTimer)
                .forEach(source::dispatch)

            assertEquals(before, source.view)
        }

    // HP mengirim status tiap 10 s; sambungan yang mati diam-diam tidak pernah memberi tahu.
    @Test
    fun silentLinkIsDropped() =
        runTest {
            val source = source()
            repeat(4) {
                advanceTimeBy(10_000)
                links.single().events.message(ControlMessage.Status(50))
            }
            assertTrue(source.state.value is WatchUiState.Ready)

            advanceTimeBy(25_100)

            assertEquals(LinkProblem.LINK_LOST, (source.state.value as WatchUiState.Disconnected).problem)
            assertTrue(links.single().closed)
        }

    private fun offer(
        confirm: () -> Unit = {},
        cancel: () -> Unit = {},
    ): () -> WatchOpened = { WatchOpened.Offer("482913", confirm, cancel) }

    @Test
    fun offerShowsTheCodeAndConfirmConnects() =
        runTest {
            var source: RealWatchSource? = null
            var whileConfirming: WatchUiState? = null
            answer =
                offer(confirm = {
                    whileConfirming = source?.state?.value
                    answer = null
                })
            source = source()
            assertEquals(WatchUiState.Pairing("482913"), source.state.value)

            source.dispatch(WatchAction.ConfirmPairing)

            assertEquals(WatchUiState.Pairing("482913", waiting = true), whileConfirming)
            assertTrue(source.state.value is WatchUiState.Ready)
            assertEquals(listOf(true, false), opens)
        }

    @Test
    fun cancelGoesBackToUnpaired() =
        runTest {
            var cancelled = false
            answer = offer(cancel = { cancelled = true })
            val source = source()

            source.dispatch(WatchAction.CancelPairing)
            advanceTimeBy(60_000)

            assertTrue(cancelled)
            assertEquals(WatchUiState.Unpaired, source.state.value)
            assertEquals("tawaran yang dibatalkan tidak boleh muncul lagi sendiri", 1, opens.size)
        }

    @Test
    fun rejectedPairingEndsAtUnpaired() =
        runTest {
            answer = offer(confirm = { throw IOException("Pemasangan dibatalkan") })
            val source = source()

            source.dispatch(WatchAction.ConfirmPairing)
            advanceTimeBy(60_000)

            assertEquals(WatchUiState.Unpaired, source.state.value)
            assertEquals(1, opens.size)
        }

    @Test
    fun noPhoneLeftShowsUnpairedAndSearchingAgainLooksForPairing() =
        runTest {
            answer = { WatchOpened.NotPaired }
            val source = source()
            assertEquals(WatchUiState.Unpaired, source.state.value)

            answer = null
            source.dispatch(WatchAction.Reconnect)

            assertTrue(source.state.value is WatchUiState.Ready)
            assertEquals(true, opens.last())
        }

    @Test
    fun byeShowsSessionEnded() =
        runTest {
            val source = source()

            links.single().events.message(ControlMessage.Bye)
            links.single().events.lost()

            assertEquals(LinkProblem.SESSION_ENDED, (source.state.value as WatchUiState.Disconnected).problem)
            assertTrue(links.single().closed)
        }

    @Test
    fun oldVersionAsksForUpdateAndStops() =
        runTest {
            answer = { throw VersionException() }
            val source = source()

            advanceTimeBy(60_000)

            assertEquals(LinkProblem.UPDATE_NEEDED, (source.state.value as WatchUiState.Disconnected).problem)
            assertEquals(1, opens.size)
        }
}
