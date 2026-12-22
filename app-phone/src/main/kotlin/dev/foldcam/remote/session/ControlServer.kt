package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.transport.CommandLedger
import dev.foldcam.remote.transport.Connection
import dev.foldcam.remote.transport.ControlClient
import java.io.IOException
import kotlin.concurrent.thread

private const val STATUS_MS = 10_000L

/** Sisi HP kanal kontrol, sama untuk TCP dan RFCOMM. */
class ControlServer(
    private val host: () -> String?,
    private val battery: () -> Int,
    private val ledger: CommandLedger,
    private val statusMs: Long = STATUS_MS,
    private val press: () -> String?,
) {
    /** Memblokir sampai jam menutup sambungan. */
    fun serve(connection: Connection) {
        val client = ControlClient(connection)
        client.send(ControlMessage.Welcome(host()))
        client.send(ControlMessage.Status(battery()))
        val status =
            thread(name = "foldcam-status", isDaemon = true) {
                try {
                    while (true) {
                        Thread.sleep(statusMs)
                        client.send(ControlMessage.Status(battery()))
                    }
                } catch (_: InterruptedException) {
                    // Sambungan selesai.
                } catch (_: IOException) {
                    // Jam menutup sambungan; pembaca yang membereskannya.
                }
            }
        try {
            client.readLoop { message -> reply(message)?.let(client::send) }
        } finally {
            status.interrupt()
        }
    }

    private fun reply(message: ControlMessage): ControlMessage? =
        when (message) {
            is ControlMessage.Shutter -> {
                val failure = ledger.runOnce(message.id, press)
                if (failure == null) ControlMessage.ShotOk(message.id) else ControlMessage.ShotFailed(message.id, failure)
            }
            is ControlMessage.Ping -> ControlMessage.Pong(message.sentAtMs)
            else -> null
        }
}
