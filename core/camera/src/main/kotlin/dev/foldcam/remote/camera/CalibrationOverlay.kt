package dev.foldcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.os.Handler
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout

private const val POLL_MS = 500L
private const val WAIT_CAMERA_MS = 10_000L
private const val DIM = 0x33000000

/**
 * Lapisan di atas kamera untuk mencatat letak tombol shutter. Ketukannya ditelan, jadi tidak memotret.
 * Semua fungsi dipanggil di main thread.
 */
internal class CalibrationOverlay(
    private val service: AccessibilityService,
    private val main: Handler,
) {
    /** Dibaca dari thread sambungan untuk menolak perintah. */
    @Volatile
    var attached = false
        private set

    private var root: FrameLayout? = null
    private var done: ((ShutterPoint?) -> Unit)? = null
    private var waitedMs = 0L

    private val watch =
        object : Runnable {
            override fun run() {
                val window = service.rootInActiveWindow
                val camera = window?.takeIf { profileFor(it.packageName) != null }
                when {
                    !attached && camera != null -> show(camera.screenBounds())
                    !attached && waitedMs >= WAIT_CAMERA_MS -> return finish(null)
                    !attached -> waitedMs += POLL_MS
                    camera == null && window != null && isElsewhere(window.packageName, window.viewIdResourceName) ->
                        return finish(null)
                }
                main.postDelayed(this, POLL_MS)
            }
        }

    fun start(onDone: (ShutterPoint?) -> Unit) {
        finish(null)
        done = onDone
        waitedMs = 0
        main.post(watch)
    }

    fun stop() = finish(null)

    private fun finish(point: ShutterPoint?) {
        main.removeCallbacks(watch)
        root?.let { runCatching { windows().removeView(it) } }
        root = null
        attached = false
        done?.also { done = null }?.invoke(point)
    }

    // Menyentuh lapisan bisa menjadikannya jendela aktif; itu bukan "pindah". Layar FoldCam sendiri
    // (misalnya sesudah tombol kembali di kamera) tetap pindah.
    private fun isElsewhere(
        packageName: CharSequence?,
        viewId: String?,
    ) = packageName?.toString() != service.packageName || viewId?.endsWith("foldcam_calibration") != true

    private fun windows() = service.getSystemService(WindowManager::class.java)

    @SuppressLint("ClickableViewAccessibility")
    private fun show(camera: Bounds) {
        val view = FrameLayout(service).apply { id = R.id.foldcam_calibration }
        view.setBackgroundColor(DIM)
        prompt(view, camera)
        val params =
            WindowManager
                .LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
        windows().addView(view, params)
        root = view
        attached = true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun prompt(
        view: FrameLayout,
        camera: Bounds,
    ) {
        view.removeAllViews()
        view.addPanel(R.string.calibration_prompt, CalibrationButton(R.string.calibration_cancel, primary = false) { finish(null) })
        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                shutterPointAt(event.rawX, event.rawY, camera)?.let { confirm(view, camera, it, event.rawX, event.rawY) }
            }
            true
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun confirm(
        view: FrameLayout,
        camera: Bounds,
        point: ShutterPoint,
        rawX: Float,
        rawY: Float,
    ) {
        val origin = IntArray(2).also(view::getLocationOnScreen)
        view.removeAllViews()
        view.setOnTouchListener { _, _ -> true }
        view.addMarker(rawX - origin[0], rawY - origin[1])
        view.addPanel(
            R.string.calibration_check,
            CalibrationButton(R.string.calibration_retry, primary = false) { prompt(view, camera) },
            CalibrationButton(R.string.calibration_save, primary = true) { finish(point) },
        )
    }
}
