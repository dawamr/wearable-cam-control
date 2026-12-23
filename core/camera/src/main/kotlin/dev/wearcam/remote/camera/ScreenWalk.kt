package dev.wearcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

internal fun AccessibilityNodeInfo.screenBounds(): Bounds {
    val rect = Rect().also(::getBoundsInScreen)
    return Bounds(rect.left, rect.top, rect.right, rect.bottom)
}

internal fun nodes(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
    sequence {
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            yield(node)
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                // Sebelum API 33 cache hanya bisa disegarkan per node.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) child.refresh()
                queue.addLast(child)
            }
        }
    }

// Hanya event pergantian jendela yang diminta, jadi cache node tidak pernah disegarkan sendiri:
// tanpa ini durasi rekaman dan teks zoom tidak pernah berubah.
internal fun AccessibilityService.freshRoot(): AccessibilityNodeInfo? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
    return rootInActiveWindow?.also { if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) it.refresh() }
}

/** Node yang terlihat, berpasangan dengan node aslinya untuk ditekan. */
internal fun screen(root: AccessibilityNodeInfo): List<Pair<ScreenNode, AccessibilityNodeInfo>> =
    nodes(root)
        .filter { it.isVisibleToUser }
        .map { ScreenNode(it.viewIdResourceName?.substringAfter(":id/"), it.text?.toString(), it.screenBounds()) to it }
        .toList()
