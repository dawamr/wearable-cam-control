package dev.wearcam.remote.wear.session

import dev.wearcam.remote.transport.VersionException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Satu percobaan membuka pada satu waktu. Sesudah [abandon], hasil percobaan yang sedang jalan
 * ditutup, dan permintaan yang datang selama ia masih berjalan dikerjakan sesudahnya. Permintaan yang
 * mencari tawaran pemasangan selagi percobaan tanpa itu berjalan juga menunggu gilirannya.
 */
internal class Opener(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val open: (lookForPairing: Boolean) -> WatchOpened,
    private val settle: (opened: WatchOpened?, outdated: Boolean) -> Unit,
) {
    private var epoch = 0
    private var running: Int? = null
    private var looking = false
    private var queued: Boolean? = null

    fun attempt(lookForPairing: Boolean) {
        if (running != null) {
            // Tombol ditekan selagi jam mencoba sendiri: percobaan itu tidak mencari tawaran.
            if (running != epoch || (lookForPairing && !looking)) queued = lookForPairing
            return
        }
        val asked = epoch
        running = asked
        looking = lookForPairing
        scope.launch {
            var opened: WatchOpened? = null
            var outdated = false
            var taken = false
            try {
                withContext(io) {
                    try {
                        opened = open(lookForPairing)
                    } catch (_: VersionException) {
                        outdated = true
                    } catch (_: IOException) {
                        // HP tidak bisa dihubungi.
                    } catch (_: SecurityException) {
                        // Izin Bluetooth belum diberikan.
                    }
                }
                if (asked == epoch) {
                    taken = true
                    deliver(opened, outdated)
                }
            } finally {
                running = null
                if (!taken) release(opened)
                queued?.let {
                    queued = null
                    attempt(it)
                }
            }
        }
    }

    /** Tanpa hasil dan sudah ada permintaan menunggu: layar tidak perlu menampilkan kegagalannya. */
    private fun deliver(
        opened: WatchOpened?,
        outdated: Boolean,
    ) {
        val empty = !outdated && (opened == null || opened == WatchOpened.NotPaired)
        if (empty && queued != null) return
        queued = null
        settle(opened, outdated)
    }

    fun abandon() {
        epoch++
        queued = null
    }

    private fun release(opened: WatchOpened?) {
        when (opened) {
            is WatchOpened.Link -> opened.link.close()
            is WatchOpened.Offer -> opened.cancel()
            WatchOpened.NotPaired, null -> Unit
        }
    }
}
