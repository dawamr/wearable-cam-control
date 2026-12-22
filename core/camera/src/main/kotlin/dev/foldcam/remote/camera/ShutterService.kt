package dev.foldcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

private fun findShutter(
    root: AccessibilityNodeInfo,
    profile: CameraProfile,
): AccessibilityNodeInfo? {
    val match =
        nodes(root).firstOrNull {
            it.isVisibleToUser && profile.isShutter(it.viewIdResourceName, it.text, it.contentDescription)
        }
    return generateSequence(match) { it.parent }.firstOrNull { it.isClickable }
}

private fun nodes(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
    sequence {
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            yield(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::addLast)
        }
    }

/** Menekan shutter kamera bawaan. Tidak melakukan apa pun bila jendela aktif bukan kamera bawaan yang dikenal. */
class ShutterService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())

    private val overlay by lazy { KeepAwakeOverlay(this) }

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
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    /** [onResult] menerima null bila berhasil, atau alasan gagal. */
    internal fun press(onResult: (String?) -> Unit) {
        main.post {
            val root = rootInActiveWindow
            val profile = profileFor(root?.packageName)
            if (root == null || profile == null) {
                onResult("camera_not_foreground")
            } else {
                press(root, profile, onResult)
            }
        }
    }

    private fun press(
        root: AccessibilityNodeInfo,
        profile: CameraProfile,
        onResult: (String?) -> Unit,
    ) {
        val shutter = findShutter(root, profile)
        when {
            shutter == null -> tapFallback(root, profile, onResult)
            profile.touchOnly -> {
                val bounds = Rect().also(shutter::getBoundsInScreen)
                tap(bounds.exactCenterX(), bounds.exactCenterY(), onResult)
            }
            else -> onResult(if (shutter.performAction(AccessibilityNodeInfo.ACTION_CLICK)) null else "click_failed")
        }
    }

    private fun tapFallback(
        root: AccessibilityNodeInfo,
        profile: CameraProfile,
        onResult: (String?) -> Unit,
    ) {
        val window = Rect().also(root::getBoundsInScreen)
        tap(window.left + window.width() * profile.fallbackX, window.top + window.height() * profile.fallbackY, onResult)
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
