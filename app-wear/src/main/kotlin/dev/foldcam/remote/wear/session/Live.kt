package dev.foldcam.remote.wear.session

import dev.foldcam.remote.protocol.ControlMessage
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
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val dead: (Live) -> Unit,
) {
    private var silence: Job? = null
    private val pings =
        scope.launch {
            while (isActive) {
                delay(PING_MS)
                if (!ping()) dead(this@Live)
            }
        }

    init {
        heard()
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
