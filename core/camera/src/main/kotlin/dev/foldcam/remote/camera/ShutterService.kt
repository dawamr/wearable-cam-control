package dev.foldcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.FailureReason

private fun findShutter(
    root: AccessibilityNodeInfo,
    profile: CameraProfile,
): AccessibilityNodeInfo? =
    nodes(root).firstOrNull {
        it.isVisibleToUser && profile.isShutter(it.viewIdResourceName, it.text, it.contentDescription)
    }

private fun AccessibilityNodeInfo.clickable(): AccessibilityNodeInfo? = generateSequence(this) { it.parent }.firstOrNull { it.isClickable }

/**
 * Membaca dan menekan kamera bawaan. Tidak membaca isi layar dan tidak menekan apa pun bila jendela
 * aktif bukan kamera bawaan yang dikenal.
 */
class ShutterService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())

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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    internal fun read(onResult: (ControlMessage.Camera) -> Unit) {
        main.post {
            val root = freshRoot()
            val profile = profileFor(root?.packageName)
            val seen = if (root != null && profile?.controls != null) screen(root).map { it.first } else emptyList()
            onResult(readCamera(profile, seen))
        }
    }

    /** [onResult] menerima null bila berhasil, atau alasan gagal. */
    internal fun pressShutter(
        point: ShutterPoint?,
        onResult: (String?) -> Unit,
    ) = onCamera(onResult) { root, profile ->
        val window = root.screenBounds()
        val calibrated = point?.on(window)
        val shutter = if (calibrated == null) findShutter(root, profile) else null
        when {
            calibrated != null -> tap(calibrated.first, calibrated.second, onResult)
            shutter != null -> press(shutter, profile, onResult)
            else ->
                tap(window.left + window.width * profile.fallbackX, window.top + window.height * profile.fallbackY, onResult)
        }
    }

    internal fun pressMode(
        target: CameraMode,
        onResult: (String?) -> Unit,
    ) = onControls(onResult) { profile, controls, seen ->
        nextModeTitle(controls, seen, readCamera(profile, seen).mode, target)
    }

    internal fun pressLens(
        lens: String,
        onResult: (String?) -> Unit,
    ) = onControls(onResult) { _, controls, seen -> lensChip(controls, seen, lens) }

    private fun onControls(
        onResult: (String?) -> Unit,
        find: (CameraProfile, CameraControls, List<ScreenNode>) -> ScreenNode?,
    ) = onCamera(onResult) { root, profile ->
        val seen = screen(root)
        val wanted = profile.controls?.let { controls -> find(profile, controls, seen.map { it.first }) }
        val node = seen.firstOrNull { it.first === wanted }?.second
        if (node == null) onResult(FailureReason.NOT_FOUND) else press(node, profile, onResult)
    }

    /** Di main thread, hanya bila kamera yang dikenal ada di depan. */
    private fun onCamera(
        onResult: (String?) -> Unit,
        block: (AccessibilityNodeInfo, CameraProfile) -> Unit,
    ) {
        main.post {
            val root = freshRoot()
            val profile = profileFor(root?.packageName)
            if (root == null || profile == null) {
                onResult(FailureReason.CAMERA_NOT_FOREGROUND)
            } else {
                block(root, profile)
            }
        }
    }

    // Hanya event pergantian jendela yang diminta, jadi cache node tidak pernah disegarkan sendiri:
    // tanpa ini durasi rekaman dan teks zoom tidak pernah berubah.
    private fun freshRoot(): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
        return rootInActiveWindow?.also { if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) it.refresh() }
    }

    private fun press(
        node: AccessibilityNodeInfo,
        profile: CameraProfile,
        onResult: (String?) -> Unit,
    ) {
        if (profile.touchOnly) {
            val bounds = node.screenBounds()
            tap(bounds.centerX.toFloat(), bounds.centerY.toFloat(), onResult)
        } else {
            val done = node.clickable()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            onResult(if (done) null else "click_failed")
        }
    }

    private fun tap(
        x: Float,
        y: Float,
        onResult: (String?) -> Unit,
    ) {
        val gesture =
            GestureDescription
                .Builder()
                .addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, TAP_MS))
                .build()
        val callback =
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = onResult(null)

                override fun onCancelled(gestureDescription: GestureDescription?) = onResult("gesture_cancelled")
            }
        if (!dispatchGesture(gesture, callback, main)) onResult("gesture_rejected")
    }

    internal companion object {
        private const val TAP_MS = 50L

        @Volatile
        var current: ShutterService? = null
            private set
    }
}
