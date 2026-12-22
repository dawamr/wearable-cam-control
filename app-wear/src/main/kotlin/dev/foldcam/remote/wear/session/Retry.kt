package dev.foldcam.remote.wear.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val DELAYS_MS = longArrayOf(1_000, 2_000, 4_000, 5_000)
private const val GIVE_UP_MS = 120_000L

/** Jadwal coba ulang: 1, 2, 4, lalu tiap 5 detik, berhenti sesudah 2 menit gagal terus. */
internal class Retry(
    private val scope: CoroutineScope,
    private val attempt: () -> Unit,
    private val running: (Boolean) -> Unit,
) {
    private var window: Job? = null
    private var next: Job? = null
    private var tries = 0
    private var steady = false

    /** Jadwalkan percobaan berikutnya. [sessionEnded]: HP berpamitan, jadi langsung tiap 5 detik. */
    fun again(sessionEnded: Boolean = false) {
        steady = steady || sessionEnded
        val open = window ?: openWindow()
        if (!open.isCompleted && next == null) {
            val wait = if (steady) DELAYS_MS.last() else DELAYS_MS[tries.coerceAtMost(DELAYS_MS.lastIndex)]
            next =
                scope.launch {
                    delay(wait)
                    next = null
                    tries++
                    attempt()
                }
        }
        running(!open.isCompleted)
    }

    /** Lupakan jadwalnya; percobaan gagal berikutnya membuka jendela 2 menit baru. */
    fun reset() {
        window?.cancel()
        next?.cancel()
        window = null
        next = null
        tries = 0
        steady = false
    }

    private fun openWindow(): Job =
        scope
            .launch {
                delay(GIVE_UP_MS)
                next?.cancel()
                next = null
                running(false)
            }.also { window = it }
}
