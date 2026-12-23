package dev.wearcam.remote.camera

import dev.wearcam.remote.protocol.CameraMode
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.protocol.FailureReason
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Menaruh [work] di antrean lewat [post] dan menunggu hasilnya. Bila pemanggil sudah menyerah saat giliran
 * tiba, [work] tidak dijalankan; pekerjaan yang lama memeriksa `wanted` lagi sebelum menekan. Tanpa ini
 * tekanan yang sudah dilaporkan gagal masih bisa jalan belakangan, di samping tekanan ulang dari jam.
 */
internal suspend fun <T : Any> handOff(
    timeoutMs: Long,
    post: (() -> Unit) -> Unit,
    work: (wanted: () -> Boolean, done: (T) -> Unit) -> Unit,
): T? =
    withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { next ->
            post {
                if (next.isActive) work({ next.isActive }) { if (next.isActive) next.resume(it) }
            }
        }
    }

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
        val service = ShutterService.current ?: return ControlMessage.Camera(open = false, serviceOff = true)
        return handOff(READ_TIMEOUT_MS, { service.reader.post(it) }) { _, done -> done(service.read()) }
            ?: ControlMessage.Camera(open = false)
    }

    /** Jendela berfokus milik kamera yang dikenal; hanya nama paketnya yang dilihat. False bila tidak terjawab. */
    suspend fun inFront(): Boolean {
        val service = ShutterService.current ?: return false
        return handOff(READ_TIMEOUT_MS, { service.reader.post(it) }) { _, done -> done(service.cameraInFront()) } ?: false
    }

    /** Menekan shutter kamera bawaan. Null bila tekanan terkirim, selain itu alasan gagalnya. */
    suspend fun pressShutter(): String? = press { service, wanted, done -> service.pressShutter(shutterPoint, wanted, done) }

    /** Satu tekanan menuju mode [target]; bisa berupa judul lain bila tujuannya tergeser keluar layar. */
    suspend fun pressMode(target: CameraMode): String? =
        press { service, wanted, done ->
            service.pressControl({ profile, controls, seen ->
                nextModeTitle(controls, seen, readCamera(profile, seen).mode, target)
            }, wanted, done)
        }

    suspend fun pressLens(lens: String): String? =
        press { service, wanted, done ->
            service.pressControl({ _, controls, seen -> lensChip(controls, seen, lens) }, wanted, done)
        }

    /** Mengetuk chip yang tersisa dari panel zoom yang menyusut. */
    suspend fun revealLenses(): String? =
        press { service, wanted, done ->
            service.pressControl({ _, controls, seen -> collapsedChip(controls, seen) }, wanted, done)
        }

    /** Menahan layar tetap menyala lewat overlay; berlaku juga bila layanan baru tersambung belakangan. */
    fun keepScreenOn(on: Boolean) {
        keepOn = on
        ShutterService.current?.showOverlay(on)
    }

    internal fun onServiceConnected(service: ShutterService) = service.showOverlay(keepOn)

    private suspend fun press(start: (ShutterService, () -> Boolean, (String?) -> Unit) -> Unit): String? {
        val service = ShutterService.current ?: return FailureReason.ACCESSIBILITY_OFF
        val outcome =
            handOff<Outcome>(PRESS_TIMEOUT_MS, { service.main.post(it) }) { wanted, done ->
                start(service, wanted) { done(Outcome(it)) }
            }
        return if (outcome == null) "timeout" else outcome.failure
    }

    private class Outcome(
        val failure: String?,
    )
}
