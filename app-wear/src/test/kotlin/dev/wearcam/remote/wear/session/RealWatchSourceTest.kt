package dev.wearcam.remote.wear.session

import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.transport.VersionException
import dev.wearcam.remote.wear.ui.state.FailReason
import dev.wearcam.remote.wear.ui.state.LinkProblem
import dev.wearcam.remote.wear.ui.state.ShotFeedback
import dev.wearcam.remote.wear.ui.state.WatchAction
import dev.wearcam.remote.wear.ui.state.WatchUiState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
class RealWatchSourceTest : RealWatchSourceFixture() {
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
            assertEquals(listOf(ControlMessage.Shutter("id0")), links.single().commands)

            links.single().events.message(ControlMessage.CommandOk("id0"))
            assertEquals(ShotFeedback.Taken(1), source.view.shot)

            advanceTimeBy(2_000)
            source.shoot()
            links.single().events.message(ControlMessage.CommandFailed("id1", "camera_not_foreground"))
            assertEquals(ShotFeedback.Failed(2, FailReason.CAMERA_NOT_FOREGROUND), source.view.shot)
        }

    @Test
    fun linkLossWhilePendingDoesNotResend() =
        runTest {
            val source = source()
            source.shoot()

            links.single().events.lost()
            assertTrue((source.state.value as WatchUiState.Disconnected).shotUnconfirmed)
            source.dispatch(WatchAction.Reconnect)
            advanceTimeBy(4_000)

            assertEquals(listOf(ControlMessage.Shutter("id0")), links.first().commands)
            assertTrue(links.last().commands.isEmpty())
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

    @Test
    fun pingsEveryOneAndAHalfSeconds() =
        runTest {
            source()

            alive(6_000)
            runCurrent()

            assertEquals(
                4,
                links
                    .single()
                    .sent
                    .filterIsInstance<ControlMessage.Ping>()
                    .size,
            )
        }

    @Test
    fun silenceOfFourAndAHalfSecondsIsALostLink() =
        runTest {
            val source = source()
            alive(12_000)
            assertTrue(source.state.value is WatchUiState.Ready)

            advanceTimeBy(4_499)
            assertTrue(source.state.value is WatchUiState.Ready)
            advanceTimeBy(2)

            assertEquals(LinkProblem.LINK_LOST, source.lost.problem)
            assertTrue(source.lost.retrying)
            assertTrue(links.single().closed)
        }

    @Test
    fun retriesAfter1247Then5Seconds() =
        runTest {
            reachable = false
            source()

            advanceTimeBy(22_100)

            assertEquals(listOf(0L, 1_000, 3_000, 7_000, 12_000, 17_000, 22_000), openedAt)
            assertEquals("hanya pembukaan pertama yang mencari pairing", listOf(true) + List(6) { false }, opens)
        }

    @Test
    fun stopsRetryingAfterTwoMinutes() =
        runTest {
            reachable = false
            val source = source()
            assertTrue(source.lost.retrying)

            advanceTimeBy(121_000)
            val tried = opens.size
            advanceTimeBy(60_000)

            assertEquals(tried, opens.size)
            assertEquals(false, source.lost.retrying)

            source.dispatch(WatchAction.Reconnect)
            advanceTimeBy(1_001)
            assertEquals("tombol membuka jendela baru", tried + 2, opens.size)
            assertTrue(source.lost.retrying)
        }

    @Test
    fun anEndedSessionIsRetriedEveryFiveSeconds() =
        runTest {
            val source = source()
            links.single().events.message(ControlMessage.Bye)
            reachable = false

            advanceTimeBy(15_100)

            assertEquals(listOf(0L, 5_000, 10_000, 15_000), openedAt)
            assertEquals(LinkProblem.SESSION_ENDED, source.lost.problem)
        }

    @Test
    fun tappingReconnectWhileOpeningOpensOnce() =
        runTest {
            val source = source(StandardTestDispatcher(testScheduler))

            repeat(3) { source.dispatch(WatchAction.Reconnect) }
            runCurrent()

            assertEquals(1, opens.size)
            assertEquals(1, links.size)
        }

    /** Sumber yang percobaan otomatisnya sedang berjalan, ditahan di io, sesudah percobaan pertama gagal. */
    private fun TestScope.retryingAutomatically(onOpen: () -> Unit): Pair<RealWatchSource, HeldDispatcher> {
        answer = {
            onOpen()
            throw IOException("HP tidak menyala")
        }
        val io = HeldDispatcher(StandardTestDispatcher(testScheduler))
        val source = source(io)
        runCurrent()
        io.hold()
        advanceTimeBy(1_001)
        return source to io
    }

    @Test
    fun aReconnectTapDuringAnAutomaticRetryLooksForPairingNext() =
        runTest {
            var source: RealWatchSource? = null
            val screenAtOpen = mutableListOf<WatchUiState>()
            val (opened, io) = retryingAutomatically { source?.let { screenAtOpen += it.state.value } }
            source = opened

            opened.dispatch(WatchAction.Reconnect)
            io.release()
            runCurrent()

            assertEquals(listOf(false, true), opens.takeLast(2))
            // Percobaan kedua mulai selagi layar masih "menyambung": kegagalan yang pertama tidak ditampilkan.
            assertEquals(
                listOf(WatchUiState.Connecting::class, WatchUiState.Connecting::class),
                screenAtOpen.map { it::class },
            )
        }

    @Test
    fun aReconnectTapDuringARetryThatConnectsOpensOnce() =
        runTest {
            val (source, io) = retryingAutomatically {}

            source.dispatch(WatchAction.Reconnect)
            answer = null
            io.release()
            runCurrent()

            assertEquals(1, links.size)
            assertEquals(false, opens.last())
            assertTrue(source.state.value is WatchUiState.Ready)
        }

    @Test
    fun pauseClosesAndStopsRetrying() =
        runTest {
            val source = source()

            source.pause()
            advanceTimeBy(60_000)

            assertTrue(links.single().closed)
            assertEquals(1, opens.size)
            assertTrue(source.state.value is WatchUiState.Connecting)

            reachable = false
            source.resume()
            advanceTimeBy(1_100)
            source.pause()
            val tried = opens.size
            advanceTimeBy(60_000)
            assertEquals(tried, opens.size)
        }

    @Test
    fun resumeConnectsAgain() =
        runTest {
            val source = source()
            source.pause()

            source.resume()
            source.resume()

            assertEquals(2, links.size)
            assertTrue(source.state.value is WatchUiState.Ready)
            assertEquals(true, opens.last())
        }

    @Test
    fun aLinkOpenedForAPausedScreenIsClosedAndResumeTriesAfresh() =
        runTest {
            val source = source(StandardTestDispatcher(testScheduler))

            source.pause()
            source.resume()
            runCurrent()

            assertEquals(2, links.size)
            assertEquals(listOf(true, false), links.map { it.closed })
            assertTrue(source.state.value is WatchUiState.Ready)
        }

    @Test
    fun pendingShotIsNotResentByARetry() =
        runTest {
            val source = source()
            source.shoot()

            advanceTimeBy(4_600)
            advanceTimeBy(1_100)

            assertEquals(2, links.size)
            assertEquals(listOf(ControlMessage.Shutter("id0")), links.first().commands)
            assertTrue(links.last().commands.isEmpty())
        }

    private fun onBluetooth() {
        transport = TransportKind.BLUETOOTH
        host = "10.0.0.2"
    }

    private fun wifiAnswers(before: () -> Unit = {}) {
        upgrade = {
            before()
            FakeLink(TransportKind.WIFI, "10.0.0.2", log).also { links += it }
        }
    }

    @Test
    fun probesWifiEveryThirtySecondsOnBluetooth() =
        runTest {
            onBluetooth()
            source()

            alive(90_000)
            runCurrent()

            assertEquals(listOf(30_000L, 60_000, 90_000), probes.map { it.first })
        }

    @Test
    fun neverProbesOnWifi() =
        runTest {
            host = "10.0.0.2"
            source()

            alive(90_000)

            assertTrue(probes.isEmpty())
        }

    @Test
    fun failedProbeKeepsBluetooth() =
        runTest {
            onBluetooth()
            val source = source()

            alive(31_500)

            assertEquals(TransportKind.BLUETOOTH, source.view.transport)
            assertEquals(false, links.single().closed)
        }

    @Test
    fun successfulProbeSwitchesWithoutDisconnecting() =
        runTest {
            onBluetooth()
            wifiAnswers()
            val source = source()
            val old = links.single()
            val seen = mutableListOf<WatchUiState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { source.state.collect { seen += it } }
            alive(28_500)
            log.clear()

            advanceTimeBy(1_501)

            assertEquals(TransportKind.WIFI, source.view.transport)
            assertEquals(
                "decoder lama lepas dulu, Bluetooth ditutup terakhir",
                listOf("BLUETOOTH surface", "WIFI surface", "WIFI start", "BLUETOOTH close"),
                log,
            )
            assertTrue(seen.all { it is WatchUiState.Ready })

            old.events.lost()
            assertTrue(source.state.value is WatchUiState.Ready)
        }

    @Test
    fun bluetoothVideoCutByThePhoneDuringTheProbeIsNotADisconnect() =
        runTest {
            onBluetooth()
            wifiAnswers(before = { links.first().events.videoLost() })
            val source = source()

            alive(30_000)
            runCurrent()

            assertEquals(TransportKind.WIFI, source.view.transport)
        }

    @Test
    fun aLinkLostDuringAFailedProbeIsReportedAfterwards() =
        runTest {
            onBluetooth()
            upgrade = {
                links.first().events.videoLost()
                null
            }
            val source = source()

            alive(30_000)
            runCurrent()

            assertEquals(LinkProblem.LINK_LOST, source.lost.problem)
        }

    /** io yang bisa ditahan, supaya uji Wi-Fi tetap "sedang berjalan". */
    private class HeldDispatcher(
        private val real: CoroutineDispatcher,
    ) : CoroutineDispatcher() {
        private var held: MutableList<Pair<CoroutineContext, Runnable>>? = null

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            held?.add(context to block) ?: real.dispatch(context, block)
        }

        fun hold() {
            held = mutableListOf()
        }

        fun release() {
            val waiting = held.orEmpty()
            held = null
            waiting.forEach { (context, block) -> real.dispatch(context, block) }
        }
    }

    /** Sumber lewat Bluetooth dengan uji Wi-Fi yang sedang berjalan sampai [HeldDispatcher.release]. */
    private fun TestScope.probing(): Pair<RealWatchSource, HeldDispatcher> {
        onBluetooth()
        val io = HeldDispatcher(StandardTestDispatcher(testScheduler))
        val source = source(io)
        runCurrent()
        alive(28_500)
        io.hold()
        advanceTimeBy(1_501)
        return source to io
    }

    @Test
    fun controlLostDuringAProbeIsADisconnectAtOnce() =
        runTest {
            val (source, _) = probing()

            links.single().events.lost()
            runCurrent()

            assertEquals(LinkProblem.LINK_LOST, source.lost.problem)
        }

    @Test
    fun silenceDuringAProbeIsADisconnectAtOnce() =
        runTest {
            val (source, _) = probing()

            advanceTimeBy(4_500)

            assertEquals(LinkProblem.LINK_LOST, source.lost.problem)
        }

    @Test
    fun videoCutDuringAProbeWaitsForTheProbe() =
        runTest {
            val (source, io) = probing()

            links.single().events.videoLost()
            runCurrent()
            assertTrue(source.state.value is WatchUiState.Ready)
            io.release()
            runCurrent()

            assertEquals(LinkProblem.LINK_LOST, source.lost.problem)
        }

    @Test
    fun videoCutOutsideAProbeIsADisconnect() =
        runTest {
            val source = source()

            links.single().events.videoLost()

            assertEquals(LinkProblem.LINK_LOST, source.lost.problem)
        }

    @Test
    fun theSwitchWaitsForAPendingShot() =
        runTest {
            onBluetooth()
            val source = source()
            wifiAnswers(before = { source.shoot() })

            alive(30_000)
            runCurrent()
            assertEquals(TransportKind.BLUETOOTH, source.view.transport)

            links.first().events.message(ControlMessage.CommandOk("id0"))
            advanceTimeBy(200)

            assertEquals(TransportKind.WIFI, source.view.transport)
            assertEquals(ShotFeedback.Taken(1), source.view.shot)
        }

    @Test
    fun statusCarriesTheCurrentHost() =
        runTest {
            onBluetooth()
            host = null
            source()
            alive(30_000)
            runCurrent()
            assertTrue(probes.isEmpty())

            links.single().events.message(ControlMessage.Status(50, "10.0.0.9"))
            alive(30_000)
            runCurrent()

            assertEquals(listOf("10.0.0.9"), probes.map { it.second })
        }

    @Test
    fun aWifiLinkThatArrivesAfterPauseIsClosed() =
        runTest {
            onBluetooth()
            val source = source()
            wifiAnswers(before = { source.pause() })

            alive(30_000)
            runCurrent()

            assertEquals(listOf(true, true), links.map { it.closed })
            assertTrue(source.state.value is WatchUiState.Connecting)
        }

    private fun offer(
        confirm: () -> Unit = {},
        cancel: () -> Unit = {},
        hasPhone: Boolean = false,
    ): () -> WatchOpened = { WatchOpened.Offer("482913", confirm, cancel, hasPhone) }

    @Test
    fun cancellingAnOfferGoesBackToThePhoneAlreadyPaired() =
        runTest {
            answer = offer(cancel = { answer = null }, hasPhone = true)
            val source = source()
            answer = null

            source.dispatch(WatchAction.CancelPairing)

            assertTrue(source.state.value is WatchUiState.Ready)
            assertEquals(listOf(true, false), opens)
        }

    @Test
    fun aRejectedOfferGoesBackToThePhoneAlreadyPaired() =
        runTest {
            answer =
                offer(
                    confirm = {
                        answer = null
                        throw IOException("Pemasangan dibatalkan")
                    },
                    hasPhone = true,
                )
            val source = source()

            source.dispatch(WatchAction.ConfirmPairing)

            assertTrue(source.state.value is WatchUiState.Ready)
            assertEquals(listOf(true, false), opens)
        }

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
