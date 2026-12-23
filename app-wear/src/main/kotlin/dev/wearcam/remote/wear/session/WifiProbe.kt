package dev.wearcam.remote.wear.session

import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.transport.PhoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PROBE_MS = 30_000L
private const val SHOT_POLL_MS = 100L

/** Selama lewat Bluetooth, tiap 30 detik mencoba kembali ke Wi-Fi. */
internal class WifiProbe(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val upgrade: (PhoneId, String) -> WatchLink?,
    private val shotPending: () -> Boolean,
    private val found: (WatchLink, PhoneId) -> Unit,
) {
    fun follow(
        live: Live,
        dead: (Live) -> Unit,
    ): Job? =
        if (live.link.transport != TransportKind.BLUETOOTH) {
            null
        } else {
            scope.launch {
                while (true) {
                    delay(PROBE_MS)
                    val host = live.host
                    if (host != null && !shotPending()) probe(live, host, dead)
                }
            }
        }

    private suspend fun probe(
        live: Live,
        host: String,
        dead: (Live) -> Unit,
    ) {
        var better: WatchLink? = null
        var taken = false
        // HP memutus video Bluetooth begitu video Wi-Fi tersambung, jadi putusnya video selama ini ditunda.
        live.probing = true
        try {
            withContext(io) { better = upgrade(live.phone, host) }
            // Hasil jepretan yang ditunggu masih akan datang lewat Bluetooth.
            while (better != null && shotPending()) delay(SHOT_POLL_MS)
            better?.let {
                taken = true
                found(it, live.phone)
            }
        } finally {
            live.probing = false
            if (!taken) better?.close()
        }
        if (!taken && live.videoLost) dead(live)
    }
}
