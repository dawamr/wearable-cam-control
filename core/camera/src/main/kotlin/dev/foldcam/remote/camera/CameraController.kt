package dev.foldcam.remote.camera

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Pintu tunggal ke layanan aksesibilitas. */
object CameraController {
    private const val PRESS_TIMEOUT_MS = 3_000L
    private const val READ_TIMEOUT_MS = 1_000L

    @Volatile
    private var keepOn = false

    /** Didahulukan di atas node: yang dikalibrasi pengguna adalah kasus saat node salah. */
    @Volatile
    var shutterPoint: ShutterPoint? = null

    val available: Boolean
        get() = ShutterService.current != null

    /** True hanya selagi lapisan kalibrasi terpasang; perintah jam ditolak selama itu. */
    val calibrating: Boolean
        get() = ShutterService.current?.calibrating == true

    /**
     * Memasang lapisan di atas kamera begitu kamera yang dikenal ada di depan. [onDone] dipanggil sekali di
     * main thread: titik yang disimpan pengguna, atau null bila batal.
     */
    fun calibrate(onDone: (ShutterPoint?) -> Unit) {
        val service = ShutterService.current
        if (service == null) onDone(null) else service.calibrate(onDone)
    }

    /** Keadaan kamera sekarang; `open = false` bila layanan mati atau tidak menjawab. */
    suspend fun read(): ControlMessage.Camera {
        val closed = ControlMessage.Camera(open = false)
        val service = ShutterService.current ?: return closed
        return await(READ_TIMEOUT_MS, service::read) ?: closed
    }

    /** Menekan shutter kamera bawaan. Null bila tekanan terkirim, selain itu alasan gagalnya. */
    suspend fun pressShutter(): String? = press { service, done -> service.pressShutter(shutterPoint, done) }

    /** Satu tekanan menuju mode [target]; bisa berupa judul lain bila tujuannya tergeser keluar layar. */
    suspend fun pressMode(target: CameraMode): String? =
        press { service, done ->
            service.pressControl({ profile, controls, seen ->
                nextModeTitle(controls, seen, readCamera(profile, seen).mode, target)
            }, done)
        }

    suspend fun pressLens(lens: String): String? =
        press { service, done -> service.pressControl({ _, controls, seen -> lensChip(controls, seen, lens) }, done) }

    /** Menahan layar tetap menyala lewat overlay; berlaku juga bila layanan baru tersambung belakangan. */
    fun keepScreenOn(on: Boolean) {
        keepOn = on
        ShutterService.current?.showOverlay(on)
    }

    internal fun onServiceConnected(service: ShutterService) = service.showOverlay(keepOn)

    private suspend fun press(start: (ShutterService, (String?) -> Unit) -> Unit): String? {
        val service = ShutterService.current ?: return "accessibility_off"
        val outcome = await<Outcome>(PRESS_TIMEOUT_MS) { done -> start(service) { done(Outcome(it)) } }
        return if (outcome == null) "timeout" else outcome.failure
    }

    private suspend fun <T : Any> await(
        timeoutMs: Long,
        start: ((T) -> Unit) -> Unit,
    ): T? = withTimeoutOrNull(timeoutMs) { suspendCancellableCoroutine { next -> start { if (next.isActive) next.resume(it) } } }

    private class Outcome(
        val failure: String?,
    )
}
