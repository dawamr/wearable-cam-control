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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private val KEY = ByteArray(32) { 5 }
private val QUIET = Heartbeat(intervalMs = 60_000, deadMs = 180_000)
private val FAST = Heartbeat(intervalMs = 20, deadMs = 200)

class ControlServerTest {
    private var presses = 0
    private val deaths = AtomicInteger()
    private val watch = LineSigner(KEY, Side.WATCH)

    private fun server(
        heartbeat: Heartbeat = QUIET,
        press: () -> String? = { null.also { presses++ } },
    ) = ControlServer(
        { "192.168.1.5" },
        { 80 },
        CommandLedger(),
        heartbeat = heartbeat,
        onDead = { deaths.incrementAndGet() },
        press = press,
    )

    private fun exchange(vararg messages: ControlMessage): List<ControlMessage> {
        val input = messages.joinToString("") { watch.sign(it) + "\n" }
        val output = ByteArrayOutputStream()
        server().serve(Connection(ByteArrayInputStream(input.toByteArray()), output) {}, KEY)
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
    fun welcomeAndBatteryComeBeforeAnyReply() {
        assertEquals(
            listOf(ControlMessage.Welcome("192.168.1.5"), ControlMessage.Status(80, "192.168.1.5"), ControlMessage.Pong(7)),
            exchange(ControlMessage.Ping(7)),
        )
    }

    @Test
    fun repeatedShutterIdPressesOnce() {
        val replies = exchange(ControlMessage.Shutter("a"), ControlMessage.Shutter("a"))

        assertEquals(1, presses)
        assertEquals(listOf(ControlMessage.CommandOk("a"), ControlMessage.CommandOk("a")), replies.drop(2))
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
            server(FAST) {
                Thread.sleep(400)
                null
            }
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
        watchEnd.hearUntil { it is ControlMessage.Status }

        server.bye()

        assertEquals(ControlMessage.Bye, watchEnd.hear())
        server.drop()
        serving.join(2_000)
        assertTrue(!serving.isAlive)
    }
}
