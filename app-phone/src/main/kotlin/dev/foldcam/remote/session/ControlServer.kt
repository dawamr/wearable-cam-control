package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.LineSigner
import dev.foldcam.remote.protocol.Side
import dev.foldcam.remote.transport.CommandLedger
import dev.foldcam.remote.transport.Connection
import dev.foldcam.remote.transport.ControlClient
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val STATUS_MS = 10_000L
private const val BYE_TIMEOUT_MS = 500L
private const val WATCHER_STOP_MS = 1_000L

data class Heartbeat(
    val intervalMs: Long = 1_500,
    val deadMs: Long = 4_500,
    /** Selang membaca layar kamera selama jam tersambung. */
    val cameraMs: Long = 500,
)

/** Yang dilaporkan HP ke jam. */
class PhoneReadings(
    val host: () -> String?,
    val battery: () -> Int,
    val camera: () -> ControlMessage.Camera,
)

/** Sisi HP kanal kontrol, sama untuk TCP dan RFCOMM. */
class ControlServer(
    private val phone: PhoneReadings,
    private val ledger: CommandLedger,
    private val heartbeat: Heartbeat = Heartbeat(),
    private val onDead: () -> Unit = {},
    private val run: (ControlMessage.Command) -> String?,
) {
    private val live = CopyOnWriteArrayList<ControlClient>()

    /** Nomor sambungan terbaru: matinya sambungan yang sudah tergantikan tidak memutus preview. */
    private val latest = AtomicInteger()

    /** Memblokir sampai jam menutup sambungan atau diam melewati batas. */
    fun serve(
        connection: Connection,
        sessionKey: ByteArray,
    ) {
        val client = ControlClient(connection, LineSigner(sessionKey, Side.PHONE))
        val mine = latest.incrementAndGet()
        client.send(ControlMessage.Welcome(phone.host()))
        client.send(status())
        val seen = phone.camera()
        client.send(seen)
        val watcher = CameraWatcher(client, seen).also { it.start() }
        val pulse = Pulse(client).also { it.start() }
        live += client
        try {
            client.readLoop { message ->
                pulse.busy = true
                reply(message)?.let(client::send)
                // Jam menunggu keadaan sesudah perintahnya, sekalipun sama dengan yang terakhir dikirim.
                if (message is ControlMessage.Command) watcher.resend()
                pulse.heard()
                pulse.busy = false
            }
        } catch (e: IOException) {
            // Menutup sambungan yang diam juga menggagalkan bacaannya.
            if (!pulse.dead) throw e
        } finally {
            pulse.interrupt()
            watcher.stopReading()
            live -= client
            if (pulse.dead && latest.get() == mine) onDead()
        }
    }

    /** Berpamitan sebelum sesi ditutup; dikirim di thread sendiri karena dipanggil dari thread utama. */
    fun bye() {
        thread(name = "foldcam-bye", isDaemon = true) {
            live.forEach { runCatching { it.send(ControlMessage.Bye) } }
        }.join(BYE_TIMEOUT_MS)
    }

    /** Memutus semua jam yang tersambung. */
    fun drop() = live.forEach { it.close() }

    // Alamat ikut dikirim: Wi-Fi HP bisa baru muncul sesudah jam tersambung lewat Bluetooth.
    private fun status() = ControlMessage.Status(phone.battery(), phone.host())

    private fun reply(message: ControlMessage): ControlMessage? =
        when (message) {
            is ControlMessage.Command -> {
                val failure = ledger.runOnce(message.id) { run(message) }
                if (failure == null) ControlMessage.CommandOk(message.id) else ControlMessage.CommandFailed(message.id, failure)
            }
            is ControlMessage.Ping -> ControlMessage.Pong(message.sentAtMs)
            else -> null
        }

    /** Mengirim keadaan kamera tiap kali berubah; di thread sendiri supaya bacaan lambat tidak menahan detak. */
    private inner class CameraWatcher(
        private val client: ControlClient,
        private var sent: ControlMessage.Camera,
    ) : Thread("foldcam-camera") {
        private val asked = AtomicBoolean()

        /** Permintaan yang belum terjawab: bacaan yang masih ditahan tidak menghabiskannya. */
        private var resendDue = false

        private var closedReads = 0

        init {
            isDaemon = true
        }

        /** Bacaan berikutnya yang layak kirim dikirim, sekalipun tidak berubah. */
        fun resend() = asked.set(true)

        fun stopReading() {
            interrupt()
            join(WATCHER_STOP_MS)
        }

        override fun run() {
            try {
                while (!isInterrupted) {
                    sleep(heartbeat.cameraMs)
                    // Diambil sebelum membaca, supaya yang dikirim pasti dibaca sesudah perintahnya.
                    if (asked.getAndSet(false)) resendDue = true
                    report(phone.camera())
                }
            } catch (_: InterruptedException) {
                // Sambungan selesai.
            } catch (_: IOException) {
                // Jam menutup sambungan; pembaca yang membereskannya.
            }
        }

        private fun report(now: ControlMessage.Camera) {
            val closed = !now.open && !now.serviceOff
            closedReads = if (closed) closedReads + 1 else 0
            // Satu bacaan gagal belum berarti kameranya tertutup: tunggu bacaan kedua.
            val unproven = closed && sent.open && closedReads < 2
            if (!unproven && (resendDue || now != sent)) {
                client.send(now)
                sent = now
                resendDue = false
            }
        }
    }

    /** Mengirim detak dan status, dan menutup sambungan yang diam terlalu lama. */
    private inner class Pulse(
        private val client: ControlClient,
    ) : Thread("foldcam-pulse") {
        /** null sampai detak pertama: sebelum itu jam masih memilih jalur dan belum berdetak. */
        @Volatile
        private var heardAt: Long? = null

        /** Selama perintah dikerjakan bacaan berhenti, jadi diamnya bukan salah jam. */
        @Volatile
        var busy = false

        @Volatile
        var dead = false

        init {
            isDaemon = true
        }

        fun heard() {
            heardAt = System.nanoTime()
        }

        override fun run() {
            var statusAt = System.nanoTime()
            try {
                while (true) {
                    sleep(heartbeat.intervalMs)
                    val now = System.nanoTime()
                    val silentFor = heardAt?.let { now - it } ?: 0
                    if (!busy && silentFor >= TimeUnit.MILLISECONDS.toNanos(heartbeat.deadMs)) {
                        dead = true
                        client.close()
                        return
                    }
                    client.send(ControlMessage.Ping(TimeUnit.NANOSECONDS.toMillis(now)))
                    if (now - statusAt >= TimeUnit.MILLISECONDS.toNanos(STATUS_MS)) {
                        client.send(status())
                        statusAt = now
                    }
                }
            } catch (_: InterruptedException) {
                // Sambungan selesai.
            } catch (_: IOException) {
                // Jam menutup sambungan; pembaca yang membereskannya.
            }
        }
    }
}
