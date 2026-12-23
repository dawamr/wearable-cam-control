package dev.wearcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/** Overlay 1x1 yang tidak bisa disentuh; selama terpasang layar tidak mati. Panggil di main thread. */
internal class KeepAwakeOverlay(
    private val service: AccessibilityService,
) {
    private var view: View? = null

    fun set(on: Boolean) {
        val windows = service.getSystemService(WindowManager::class.java)
        if (on && view == null) {
            val params =
                WindowManager
                    .LayoutParams(
                        1,
                        1,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                        PixelFormat.TRANSLUCENT,
                    ).apply { gravity = Gravity.TOP or Gravity.START }
            view = View(service).also { windows.addView(it, params) }
        } else if (!on) {
            view?.let { runCatching { windows.removeView(it) } }
            view = null
        }
    }
}
