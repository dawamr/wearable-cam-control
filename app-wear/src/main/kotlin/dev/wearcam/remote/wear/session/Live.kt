package dev.wearcam.remote.wear.session

import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.transport.PhoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val PING_MS = 1_500L

/** Tiga detak tidak terdengar berarti putus. */
private const val DEAD_MS = 4_500L

/** Sambungan yang sedang dipakai, beserta detaknya. */
internal class Live(
    val link: WatchLink,
    val phone: PhoneId,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val dead: (Live) -> Unit,
    probe: WifiProbe,
) {
    /** Alamat Wi-Fi HP terbaru, dari pesan status. */
    var host = link.host

    /** Uji Wi-Fi sedang berjalan; video yang putus selama itu hanya dicatat di [videoLost]. */
    var probing = false
    var videoLost = false

    private var silence: Job? = null
    private val pings =
        scope.launch {
            while (isActive) {
                delay(PING_MS)
                if (!ping()) dead(this@Live)
            }
        }

    private val probes: Job?

    init {
        heard()
        probes = probe.follow(this, dead)
    }

    fun heard() {
        silence?.cancel()
        silence =
            scope.launch {
                delay(DEAD_MS)
                dead(this@Live)
            }
    }

    fun close() {
        pings.cancel()
        silence?.cancel()
        probes?.cancel()
        link.close()
    }

    private suspend fun ping(): Boolean =
        withContext(io) {
            try {
                link.send(ControlMessage.Ping(TimeUnit.NANOSECONDS.toMillis(System.nanoTime())))
                true
            } catch (_: IOException) {
                false
            }
        }
}
