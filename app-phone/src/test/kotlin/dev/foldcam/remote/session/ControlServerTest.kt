package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.LineSigner
import dev.foldcam.remote.protocol.Side
import dev.foldcam.remote.transport.CommandLedger
import dev.foldcam.remote.transport.Connection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private val KEY = ByteArray(32) { 5 }
private val QUIET = Heartbeat(intervalMs = 60_000, deadMs = 180_000)
private val FAST = Heartbeat(intervalMs = 20, deadMs = 200, cameraMs = 20)
private val CLOSED = ControlMessage.Camera(open = false)
private val OPEN = ControlMessage.Camera(open = true)
private val OFF = ControlMessage.Camera(open = false, serviceOff = true)

class ControlServerTest {
    private var presses = 0
    private val deaths = AtomicInteger()
    private val watch = LineSigner(KEY, Side.WATCH)

    private fun server(
        heartbeat: Heartbeat = QUIET,
        camera: () -> ControlMessage.Camera = { CLOSED },
        run: (ControlMessage.Command) -> String? = { null.also { presses++ } },
    ) = ControlServer(
        PhoneReadings({ "192.168.1.5" }, { 80 }, camera),
        CommandLedger(),
        heartbeat = heartbeat,
        onDead = { deaths.incrementAndGet() },
        run = run,
    )

    private fun exchange(
        vararg messages: ControlMessage,
        run: (ControlMessage.Command) -> String? = { null.also { presses++ } },
    ): List<ControlMessage> {
        val input = messages.joinToString("") { watch.sign(it) + "\n" }
        val output = ByteArrayOutputStream()
        server(run = run).serve(Connection(ByteArrayInputStream(input.toByteArray()), output) {}, KEY)
        return output
            .toString()
            .trim()
            .lines()
            .map(watch::verify)
    }

    private fun Connection.say(message: ControlMessage) {
        output.write((watch.sign(message) + "\n").toByteArray())
        output.flush()
    }

    private fun Connection.hear() = ControlCodec.readLine(input)?.let(watch::verify)

    private fun Connection.hearUntil(wanted: (ControlMessage) -> Boolean): ControlMessage {
        while (true) {
            val message = checkNotNull(hear()) { "sambungan berakhir" }
            if (wanted(message)) return message
        }
    }

    @Test
    fun welcomeStatusAndCameraComeBeforeAnyReply() {
        assertEquals(
            listOf(
                ControlMessage.Welcome("192.168.1.5"),
                ControlMessage.Status(80, "192.168.1.5"),
                CLOSED,
                ControlMessage.Pong(7),
            ),
            exchange(ControlMessage.Ping(7)),
        )
    }

    @Test
    fun aRepeatedCommandIdRunsOnce() {
        val record = ControlMessage.Record("a", true)

        val replies = exchange(record, record)

        assertEquals(1, presses)
        assertEquals(listOf(ControlMessage.CommandOk("a"), ControlMessage.CommandOk("a")), replies.drop(3))
    }

    @Test
    fun aFailureCarriesItsReason() {
        val replies = exchange(ControlMessage.SetLens("a", "0.5"), run = { "not_found" })

        assertEquals(ControlMessage.CommandFailed("a", "not_found"), replies.last())
    }

    @Test(timeout = 5_000)
    fun cameraIsSentAgainOnlyWhenItChanges() {
        val (watchEnd, phoneEnd) = pipedPair()
        val reads = AtomicInteger()
        val photo = ControlMessage.Camera(open = true)
        val serving =
            thread {
                server(Heartbeat(60_000, 180_000, 20), camera = { if (reads.incrementAndGet() < 4) CLOSED else photo })
                    .serve(phoneEnd, KEY)
            }
        val heard = CopyOnWriteArrayList<ControlMessage>()
        val listening = thread { runCatching { while (true) heard += watchEnd.hear() ?: break } }

        while (reads.get() < 10) Thread.sleep(10)
        watchEnd.close()
        listOf(serving, listening).forEach { it.join(2_000) }

        assertEquals(listOf(CLOSED, photo), heard.filterIsInstance<ControlMessage.Camera>())
    }

    /** Semua pesan Camera yang didengar jam; bacaan terakhir diulang terus. */
    private fun cameraHeard(vararg reads: ControlMessage.Camera): List<ControlMessage.Camera> {
        val count = AtomicInteger()
        return listen(camera = { reads[minOf(count.getAndIncrement(), reads.lastIndex)] }) {
            while (count.get() < reads.size + 6) Thread.sleep(10)
        }
    }

    private fun listen(
        camera: () -> ControlMessage.Camera,
        run: (ControlMessage.Command) -> String? = { null },
        during: (Connection) -> Unit,
    ): List<ControlMessage.Camera> {
        val (watchEnd, phoneEnd) = pipedPair()
        val serving = thread { server(Heartbeat(60_000, 180_000, 20), camera = camera, run = run).serve(phoneEnd, KEY) }
        val heard = CopyOnWriteArrayList<ControlMessage>()
        val listening = thread { runCatching { while (true) heard += watchEnd.hear() ?: break } }

        during(watchEnd)
        watchEnd.close()
        listOf(serving, listening).forEach { it.join(2_000) }

        return heard.filterIsInstance<ControlMessage.Camera>()
    }

    @Test(timeout = 5_000)
    fun oneClosedReadIsNotReported() {
        assertEquals(listOf(OPEN), cameraHeard(OPEN, OPEN, CLOSED, OPEN))
    }

    @Test(timeout = 5_000)
    fun twoClosedReadsAreReported() {
        assertEquals(listOf(OPEN, CLOSED), cameraHeard(OPEN, OPEN, CLOSED))
    }

    @Test(timeout = 5_000)
    fun aSwitchedOffServiceIsReportedAtOnce() {
        assertEquals(listOf(OPEN, OFF, OPEN), cameraHeard(OPEN, OFF, OPEN))
    }

    @Test(timeout = 5_000)
    fun theCameraIsSentAgainAfterACommand() {
        val reads = AtomicInteger()

        val heard =
            listen(camera = { OPEN.also { reads.incrementAndGet() } }) { watchEnd ->
                watchEnd.say(ControlMessage.Shutter("a"))
                while (reads.get() < 10) Thread.sleep(10)
            }

        assertEquals(listOf(OPEN, OPEN), heard)
    }

    @Test(timeout = 5_000)
    fun aClosedReadAfterACommandStillNeedsASecond() {
        val ran = AtomicBoolean()
        val closedOnce = AtomicBoolean()
        val reads = AtomicInteger()

        val heard =
            listen(
                camera = {
                    reads.incrementAndGet()
                    if (ran.get() && closedOnce.compareAndSet(false, true)) CLOSED else OPEN
                },
                run = { null.also { ran.set(true) } },
            ) { watchEnd ->
                watchEnd.say(ControlMessage.Shutter("a"))
                while (!closedOnce.get()) Thread.sleep(10)
                val after = reads.get()
                while (reads.get() < after + 6) Thread.sleep(10)
            }

        assertEquals(listOf(OPEN, OPEN), heard)
    }

    @Test(timeout = 5_000)
    fun cameraIsNotReadAfterTheWatchLeaves() {
        val (watchEnd, phoneEnd) = pipedPair()
        val reads = AtomicInteger()
        val serving = thread { server(FAST, camera = { CLOSED.also { reads.incrementAndGet() } }).serve(phoneEnd, KEY) }
        while (reads.get() < 3) Thread.sleep(10)

        watchEnd.close()
        serving.join(2_000)
        val atClose = reads.get()
        Thread.sleep(100)

        assertFalse(serving.isAlive)
        assertEquals(atClose, reads.get())
    }

    @Test(timeout = 5_000)
    fun controlServerPingsAndAnswersPing() {
        val (watchEnd, phoneEnd) = pipedPair()
        val serving = thread { server(FAST).serve(phoneEnd, KEY) }

        watchEnd.hearUntil { it is ControlMessage.Ping }
        watchEnd.say(ControlMessage.Ping(7))

        assertEquals(ControlMessage.Pong(7), watchEnd.hearUntil { it is ControlMessage.Pong })
        watchEnd.close()
        serving.join(2_000)
        assertEquals("sambungan yang ditutup jam bukan putus", 0, deaths.get())
    }

    // Sebelum detak pertama jam masih memilih jalur (mencoba Wi-Fi bisa belasan detik).
    @Test(timeout = 5_000)
    fun aWatchStillChoosingItsPathIsNotDropped() {
        val (watchEnd, phoneEnd) = pipedPair()
        val serving = thread { server(FAST).serve(phoneEnd, KEY) }

        serving.join(600)

        assertTrue(serving.isAlive)
        assertEquals(0, deaths.get())
        watchEnd.close()
        serving.join(2_000)
    }

    @Test(timeout = 5_000)
    fun silentWatchIsDropped() {
        val (watchEnd, phoneEnd) = pipedPair()
        val serving = thread { server(FAST).serve(phoneEnd, KEY) }
        watchEnd.say(ControlMessage.Ping(1))

        serving.join(2_000)

        assertFalse(serving.isAlive)
        assertEquals(1, deaths.get())
    }

    @Test(timeout = 5_000)
    fun aSlowShutterIsNotSilence() {
        val (watchEnd, phoneEnd) = pipedPair()
        val server =
            server(FAST, run = {
                Thread.sleep(400)
                null
            })
        val serving = thread { server.serve(phoneEnd, KEY) }

        watchEnd.say(ControlMessage.Shutter("a"))

        watchEnd.hearUntil { it is ControlMessage.CommandOk }
        assertEquals(0, deaths.get())
        watchEnd.close()
        serving.join(2_000)
    }

    @Test(timeout = 5_000)
    fun aReplacedControlChannelDoesNotDropTheNewOne() {
        val server = server(FAST)
        val (staleWatchEnd, stalePhoneEnd) = pipedPair()
        val (watchEnd, phoneEnd) = pipedPair()
        val stale = thread { server.serve(stalePhoneEnd, KEY) }
        LineSigner(KEY, Side.WATCH).let {
            staleWatchEnd.output.write((it.sign(ControlMessage.Ping(1)) + "\n").toByteArray())
        }
        Thread.sleep(50)
        val fresh = thread { server.serve(phoneEnd, KEY) }
        val alive =
            thread {
                val signer = LineSigner(KEY, Side.WATCH)
                runCatching {
                    while (true) {
                        watchEnd.output.write((signer.sign(ControlMessage.Ping(1)) + "\n").toByteArray())
                        watchEnd.output.flush()
                        Thread.sleep(20)
                    }
                }
            }
        val drain = thread { while (watchEnd.input.read() >= 0) Unit }

        stale.join(2_000)

        assertFalse(stale.isAlive)
        assertEquals(0, deaths.get())
        watchEnd.close()
        listOf(fresh, alive, drain).forEach { it.join(2_000) }
    }

    @Test(timeout = 5_000)
    fun byeReachesTheWatch() {
        val (watchEnd, phoneEnd) = pipedPair()
        val server = server()
        val serving = thread { server.serve(phoneEnd, KEY) }
        watchEnd.hearUntil { it is ControlMessage.Camera }

        server.bye()

        assertEquals(ControlMessage.Bye, watchEnd.hear())
        server.drop()
        serving.join(2_000)
        assertTrue(!serving.isAlive)
    }
}
