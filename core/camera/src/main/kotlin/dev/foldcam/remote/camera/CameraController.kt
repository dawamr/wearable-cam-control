package dev.foldcam.remote.camera

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Pintu tunggal ke layanan aksesibilitas. */
object CameraController {
    private const val PRESS_TIMEOUT_MS = 3_000L

    @Volatile
    private var keepOn = false

    val available: Boolean
        get() = ShutterService.current != null

    /** Menekan shutter kamera bawaan. Null bila tekanan terkirim, selain itu alasan gagalnya. */
    suspend fun pressShutter(): String? {
        val service = ShutterService.current ?: return "accessibility_off"
        val outcome =
            withTimeoutOrNull(PRESS_TIMEOUT_MS) {
                Outcome(suspendCancellableCoroutine { next -> service.press { if (next.isActive) next.resume(it) } })
            }
        return if (outcome == null) "timeout" else outcome.failure
    }

    /** Menahan layar tetap menyala lewat overlay; berlaku juga bila layanan baru tersambung belakangan. */
    fun keepScreenOn(on: Boolean) {
        keepOn = on
        ShutterService.current?.showOverlay(on)
    }

    internal fun onServiceConnected(service: ShutterService) = service.showOverlay(keepOn)

    private class Outcome(
        val failure: String?,
    )
}
