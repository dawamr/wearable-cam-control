package dev.foldcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.view.accessibility.AccessibilityNodeInfo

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
        tap(bounds.centerX.toFloat(), bounds.centerY.toFloat(), main, onResult)
    } else {
        val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable }
        onResult(if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) null else "click_failed")
    }
}

internal fun AccessibilityService.tap(
    x: Float,
    y: Float,
    main: Handler,
    onResult: (String?) -> Unit,
) {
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
