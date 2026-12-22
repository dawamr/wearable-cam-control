package dev.foldcam.remote.wear.session

import android.view.Surface
import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.transport.PhoneId
import dev.foldcam.remote.transport.VersionException
import dev.foldcam.remote.wear.ui.state.CaptureMode
import dev.foldcam.remote.wear.ui.state.FailReason
import dev.foldcam.remote.wear.ui.state.LinkProblem
import dev.foldcam.remote.wear.ui.state.ShotFeedback
import dev.foldcam.remote.wear.ui.state.TimerSetting
import dev.foldcam.remote.wear.ui.state.WatchAction
import dev.foldcam.remote.wear.ui.state.WatchUiState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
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
class RealWatchSourceTest {
    private class FakeLink(
        override val transport: TransportKind,
        override val host: String? = null,
        private val log: MutableList<String> = mutableListOf(),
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

    private val links = mutableListOf<FakeLink>()
    private var reachable = true

    /** Jawaban pembuka berikutnya; null berarti sambungan biasa. */
    private var answer: (() -> WatchOpened)? = null

    /** Nilai lookForPairing tiap kali membuka. */
    private val opens = mutableListOf<Boolean>()
    private val phone = PhoneId("AA:BB", "Meizu", "w1", ByteArray(32))

    private var transport = TransportKind.WIFI
    private var host: String? = null
    private val log = mutableListOf<String>()

    /** Jawaban uji Wi-Fi; default tidak bisa. */
    private var upgrade: () -> FakeLink? = { null }
    private val probes = mutableListOf<Pair<Long, String>>()

    /** Waktu virtual tiap kali membuka. */
    private val openedAt = mutableListOf<Long>()

    private fun TestScope.source(io: CoroutineDispatcher? = null): RealWatchSource {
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

    private val RealWatchSource.view get() = (state.value as WatchUiState.Ready).view

    private fun RealWatchSource.shoot() = dispatch(WatchAction.Shutter)

    private fun says(message: ControlMessage) = links.last().events.message(message)

    private fun camera(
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
    fun noReplyWithinFourSecondsIsAFailure() =
        runTest {
            val source = source()

            source.shoot()
            advanceTimeBy(3_900)
            assertEquals(ShotFeedback.Pending(1), source.view.shot)
            advanceTimeBy(200)

            assertEquals(ShotFeedback.Failed(1, FailReason.NO_REPLY), source.view.shot)
        }

    @Test
    fun aLateReplyAfterTheTimeoutIsIgnored() =
        runTest {
            val source = source()
            says(camera(CameraMode.VIDEO))
            source.shoot()
            advanceTimeBy(4_100)

            says(ControlMessage.CommandOk("id0"))

            assertEquals(ShotFeedback.Failed(1, FailReason.NO_REPLY), source.view.shot)
            assertEquals(null, source.view.recordingSeconds)
        }

    @Test
    fun aCameraMessageShowsModeLensAndRecording() =
        runTest {
            val source = source()

            says(camera(CameraMode.VIDEO, recording = 7))

            assertEquals(CaptureMode.VIDEO, source.view.mode)
            assertEquals("1×", source.view.lens)
            assertEquals(listOf("0.5×", "1×", "2×"), source.view.lenses)
            assertEquals(7, source.view.recordingSeconds)
            advanceTimeBy(3_000)
            assertEquals("durasi hanya dari HP", 7, source.view.recordingSeconds)
        }

    @Test
    fun videoShutterSendsRecordOnThenOff() =
        runTest {
            val source = source()
            says(camera(CameraMode.VIDEO))

            source.shoot()
            says(ControlMessage.CommandOk("id0"))
            source.shoot()

            assertEquals(
                listOf(ControlMessage.Record("id0", true), ControlMessage.Record("id1", false)),
                links.single().commands,
            )
        }

    @Test
    fun modeAndLensSendTheirCommands() =
        runTest {
            val source = source()
            says(camera())

            source.dispatch(WatchAction.NextMode)
            says(ControlMessage.CommandFailed("id0", "not_confirmed"))
            assertEquals(ShotFeedback.Failed(1, FailReason.NOT_CHANGED), source.view.shot)
            assertEquals(CaptureMode.PHOTO, source.view.shownMode)
            source.dispatch(WatchAction.NextLens)

            assertEquals(
                listOf(ControlMessage.SetMode("id0", CameraMode.VIDEO), ControlMessage.SetLens("id1", "2")),
                links.single().commands,
            )
        }

    @Test
    fun theCountdownSendsOneCommandAtZero() =
        runTest {
            val source = source()
            says(camera())
            source.dispatch(WatchAction.CycleTimer)

            source.shoot()
            advanceTimeBy(2_900)
            assertEquals(1, source.view.countdown)
            assertTrue(links.single().commands.isEmpty())
            advanceTimeBy(200)

            assertEquals(listOf(ControlMessage.Shutter("id0")), links.single().commands)
            assertEquals(null, source.view.countdown)
        }

    @Test
    fun aCancelledOrInterruptedCountdownSendsNothing() =
        runTest {
            val source = source()
            says(camera())
            source.dispatch(WatchAction.CycleTimer)

            source.shoot()
            advanceTimeBy(1_500)
            source.dispatch(WatchAction.CancelCountdown)
            advanceTimeBy(2_000)
            says(camera())

            source.shoot()
            advanceTimeBy(1_500)
            says(ControlMessage.Camera(open = false))
            advanceTimeBy(2_000)
            says(camera())

            source.shoot()
            advanceTimeBy(1_500)
            links.single().events.lost()
            advanceTimeBy(4_000)

            assertTrue(links.all { it.commands.isEmpty() })
        }

    @Test
    fun reconnectKeepsTheTimerAndShowsThePhonesRecording() =
        runTest {
            val source = source()
            says(camera(CameraMode.VIDEO))
            source.dispatch(WatchAction.CycleTimer)
            says(camera(CameraMode.VIDEO, recording = 3))

            links.single().events.lost()
            assertEquals(3, source.lost.last.recordingSeconds)
            source.dispatch(WatchAction.Reconnect)
            says(camera(CameraMode.VIDEO, recording = 12))

            assertEquals(2, links.size)
            assertEquals(TimerSetting.S3, source.view.timer)
            assertEquals(12, source.view.recordingSeconds)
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

    private val RealWatchSource.lost get() = state.value as WatchUiState.Disconnected

    /** Majukan waktu sambil HP tetap terdengar. */
    private fun TestScope.alive(millis: Long) {
        repeat((millis / 1_500).toInt()) {
            advanceTimeBy(1_500)
            links.last().events.message(ControlMessage.Ping(0))
        }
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
