package dev.wearcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.wearcam.remote.protocol.ControlMessage
import dev.wearcam.remote.protocol.FailureReason

private fun findShutter(
    root: AccessibilityNodeInfo,
    profile: CameraProfile,
): AccessibilityNodeInfo? =
    nodes(root).firstOrNull {
        it.isVisibleToUser && profile.isShutter(it.viewIdResourceName, it.text, it.contentDescription)
    }

internal fun AccessibilityService.cameraInFront(): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
    return cameraHasFocus(windows.map { window -> SeenWindow(window.isFocused) { window.root?.packageName } })
}

/** Menjalankan [block] hanya bila kamera yang dikenal ada di depan. */
private fun AccessibilityService.onCamera(
    onResult: (String?) -> Unit,
    block: (AccessibilityNodeInfo, CameraProfile) -> Unit,
) {
    val root = freshRoot()
    val profile = profileFor(root?.packageName)
    if (root == null || profile == null) {
        onResult(FailureReason.CAMERA_NOT_FOREGROUND)
    } else {
        block(root, profile)
    }
}

/**
 * Membaca dan menekan kamera bawaan. Tidak membaca isi layar dan tidak menekan apa pun bila jendela
 * aktif bukan kamera bawaan yang dikenal.
 */
class ShutterService : AccessibilityService() {
    /** Antrean tekanan. */
    internal val main = Handler(Looper.getMainLooper())

    // Bacaan layar di thread sendiri: kamera yang macet tidak menahan main thread dan antrean tekanan.
    private val screenThread = HandlerThread("wearcam-screen")
    internal val reader by lazy { Handler(screenThread.apply { start() }.looper) }

    private val overlay by lazy { KeepAwakeOverlay(this) }

    private val calibration by lazy { CalibrationOverlay(this, main) }

    internal val calibrating: Boolean get() = calibration.attached

    internal fun calibrate(onDone: (ShutterPoint?) -> Unit) {
        main.post { calibration.start(onDone) }
    }

    override fun onServiceConnected() {
        current = this
        CameraController.onServiceConnected(this)
    }

    internal fun showOverlay(on: Boolean) {
        main.post { overlay.set(on) }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        current = null
        overlay.set(false)
        calibration.stop()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        screenThread.quitSafely()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    internal fun read(): ControlMessage.Camera {
        val root = freshRoot()
        val profile = profileFor(root?.packageName)
        val seen = if (root != null && profile?.controls != null) screen(root).map { it.first } else emptyList()
        return readCamera(profile, seen)
    }

    /** Di main thread. [onResult] menerima null bila berhasil, atau alasan gagal. */
    internal fun pressShutter(
        point: ShutterPoint?,
        wanted: () -> Boolean,
        onResult: (String?) -> Unit,
    ) = onCamera(onResult) { root, profile ->
        val window = root.screenBounds()
        val calibrated = point?.on(window)
        val shutter = if (calibrated == null) findShutter(root, profile) else null
        // Mencari di layar bisa lama; diperiksa lagi tepat sebelum menekan.
        if (wanted()) {
            when {
                calibrated != null -> tap(root.windowId, calibrated, main, onResult)
                shutter != null -> press(shutter, profile, main, onResult)
                else -> {
                    val x = window.left + window.width * profile.fallbackX
                    val y = window.top + window.height * profile.fallbackY
                    tap(root.windowId, x to y, main, onResult)
                }
            }
        }
    }

    /** Di main thread: menekan node yang dipilih [find] dari layar kamera. */
    internal fun pressControl(
        find: (CameraProfile, CameraControls, List<ScreenNode>) -> ScreenNode?,
        wanted: () -> Boolean,
        onResult: (String?) -> Unit,
    ) = onCamera(onResult) { root, profile ->
        val seen = screen(root)
        val target = profile.controls?.let { controls -> find(profile, controls, seen.map { it.first }) }
        val node = seen.firstOrNull { it.first === target }?.second
        when {
            !wanted() -> Unit
            node == null -> onResult(FailureReason.NOT_FOUND)
            else -> press(node, profile, main, onResult)
        }
    }

    internal companion object {
        @Volatile
        var current: ShutterService? = null
            private set
    }
}
