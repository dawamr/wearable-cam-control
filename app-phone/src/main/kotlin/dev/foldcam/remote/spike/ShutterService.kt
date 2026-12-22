package dev.foldcam.remote.spike

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Menekan shutter kamera bawaan. Tidak melakukan apa pun bila jendela aktif bukan kamera Oppo. */
class ShutterService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        current = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        current = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    /** [onResult] menerima null bila berhasil, atau alasan gagal. */
    fun press(onResult: (String?) -> Unit) {
        main.post {
            val root = rootInActiveWindow
            if (root == null || !isCameraForeground(root.packageName)) {
                onResult("camera_not_foreground")
                return@post
            }
            val shutter = findShutter(root)
            Log.i(
                TAG,
                "tekan: jendela=${root.className} node=${nodes(root).count()} " +
                    "clickable=${nodes(root).count { it.isClickable }} shutter=${shutter != null}",
            )
            when {
                shutter == null -> {
                    logClickable(root)
                    tapFallback(root, onResult)
                }
                needsTouchForShutter(root.packageName) -> {
                    val bounds = Rect().also(shutter::getBoundsInScreen)
                    Log.i(TAG, "Shutter lewat sentuhan di node ${shutter.viewIdResourceName}")
                    tap(bounds.exactCenterX(), bounds.exactCenterY(), onResult)
                }
                else -> {
                    Log.i(TAG, "Shutter lewat node ${shutter.viewIdResourceName}")
                    onResult(if (shutter.performAction(AccessibilityNodeInfo.ACTION_CLICK)) null else "click_failed")
                }
            }
        }
    }

    private fun findShutter(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val match =
            nodes(root).firstOrNull {
                it.isVisibleToUser && isShutterNode(it.viewIdResourceName, it.text, it.contentDescription)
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

    private fun logClickable(root: AccessibilityNodeInfo) {
        nodes(root).filter { it.isClickable }.forEach {
            Log.i(TAG, "clickable id=${it.viewIdResourceName} desc=${it.contentDescription} text=${it.text}")
        }
    }

    private fun tapFallback(
        root: AccessibilityNodeInfo,
        onResult: (String?) -> Unit,
    ) {
        val window = Rect().also(root::getBoundsInScreen)
        val x = window.left + window.width() * FALLBACK_X
        val y = window.top + window.height() * FALLBACK_Y
        Log.i(TAG, "Shutter lewat koordinat $x,$y")
        tap(x, y, onResult)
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

    companion object {
        private const val TAG = "FoldCamSpike"

        // Koordinat ternormalisasi terhadap jendela kamera; sesuaikan bila node tidak ditemukan.
        private const val FALLBACK_X = 0.5f
        private const val FALLBACK_Y = 0.9f
        private const val TAP_MS = 50L

        @Volatile
        var current: ShutterService? = null
            private set
    }
}
