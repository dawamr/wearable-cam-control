package dev.foldcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.view.accessibility.AccessibilityNodeInfo
import dev.foldcam.remote.protocol.FailureReason

private const val TAP_MS = 50L

/** Sentuhan untuk profil [CameraProfile.touchOnly], selain itu klik pada induk yang bisa diklik. */
internal fun AccessibilityService.press(
    node: AccessibilityNodeInfo,
    profile: CameraProfile,
    main: Handler,
    onResult: (String?) -> Unit,
) {
    if (profile.touchOnly) {
        val bounds = node.screenBounds()
        tap(node.windowId, bounds.centerX.toFloat() to bounds.centerY.toFloat(), main, onResult)
    } else {
        val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable }
        onResult(if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) null else "click_failed")
    }
}

/** Menyentuh [point] hanya bila yang teratas di situ jendela [target]. */
internal fun AccessibilityService.tap(
    target: Int,
    point: Pair<Float, Float>,
    main: Handler,
    onResult: (String?) -> Unit,
) {
    val (x, y) = point
    if (!reaches(x, y, target, screenWindows())) {
        onResult(FailureReason.COVERED)
        return
    }
    val gesture =
        GestureDescription
            .Builder()
            .addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, TAP_MS))
            .build()
    val callback =
        object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = onResult(null)

            override fun onCancelled(gestureDescription: GestureDescription?) = onResult("gesture_cancelled")
        }
    if (!dispatchGesture(gesture, callback, main)) onResult("gesture_rejected")
}

private fun AccessibilityService.screenWindows() =
    windows.map { window ->
        val rect = Rect().also(window::getBoundsInScreen)
        ScreenWindow(window.id, window.layer, Bounds(rect.left, rect.top, rect.right, rect.bottom))
    }
