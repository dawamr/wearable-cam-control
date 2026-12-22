package dev.foldcam.remote.wear.session

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Tawaran pairing yang sedang tampil di jam. */
internal class PairingStep(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    /** Dipanggil bila tawaran tidak jadi padahal jam sudah punya HP. */
    private val backToPhone: () -> Unit,
) {
    private var offer: WatchOpened.Offer? = null
    val active get() = offer != null

    fun show(next: WatchOpened.Offer) {
        offer = next
    }

    /** [done] tidak dipanggil bila tawarannya sudah dibatalkan. */
    fun confirm(done: (stored: Boolean) -> Unit) {
        val asked = offer ?: return
        scope.launch {
            val stored =
                withContext(io) {
                    try {
                        asked.confirm()
                        true
                    } catch (_: IOException) {
                        asked.cancel()
                        false
                    }
                }
            if (offer !== asked) return@launch
            offer = null
            done(stored)
            if (!stored && asked.hasPhone) backToPhone()
        }
    }

    /** Pengguna menolak tawaran. */
    fun decline() {
        val declined = offer ?: return
        cancel()
        if (declined.hasPhone) backToPhone()
    }

    fun cancel() {
        val dropped = offer ?: return
        offer = null
        scope.launch(io) { dropped.cancel() }
    }
}
