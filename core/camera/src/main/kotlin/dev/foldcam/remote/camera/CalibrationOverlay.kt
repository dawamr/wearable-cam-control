package dev.foldcam.remote.camera

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

private const val POLL_MS = 500L
private const val WAIT_CAMERA_MS = 10_000L
private const val DIM = 0x33000000
private const val PANEL = 0xF0151D22.toInt()
private const val SIGNAL = 0xFFFF5A1F.toInt()
private const val SECONDARY = 0xFF2A363D.toInt()
private const val MARKER_DP = 56
private const val MARKER_RING_DP = 4
private const val PANEL_TOP_DP = 72
private const val GAP_DP = 12
private const val BUTTON_DP = 48
private const val CORNER_DP = 16
private const val TEXT_SP = 16f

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
        view.addView(
            panel(R.string.calibration_prompt, button(R.string.calibration_cancel, SECONDARY) { finish(null) }),
            panelParams(),
        )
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
        val size = dp(MARKER_DP)
        val marker = View(service)
        marker.background =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(MARKER_RING_DP), SIGNAL)
            }
        marker.x = rawX - origin[0] - size / 2f
        marker.y = rawY - origin[1] - size / 2f
        view.addView(marker, FrameLayout.LayoutParams(size, size))
        view.addView(
            panel(
                R.string.calibration_check,
                button(R.string.calibration_retry, SECONDARY) { prompt(view, camera) },
                button(R.string.calibration_save, SIGNAL) { finish(point) },
            ),
            panelParams(),
        )
    }

    // Panel di atas: tombol shutter ada di bawah atau di samping.
    private fun panelParams() =
        FrameLayout
            .LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            .apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = dp(PANEL_TOP_DP)
            }

    private fun panel(
        title: Int,
        vararg buttons: View,
    ): View {
        val row = LinearLayout(service)
        buttons.forEach {
            row.addView(
                it,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(BUTTON_DP)).apply { marginStart = dp(GAP_DP) },
            )
        }
        return LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(PANEL)
            setPadding(dp(GAP_DP), dp(GAP_DP), dp(GAP_DP), dp(GAP_DP))
            // Ketukan di panel bukan letak shutter.
            isClickable = true
            addView(label(title))
            addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun label(text: Int) =
        TextView(service).apply {
            setText(text)
            setTextColor(Color.WHITE)
            textSize = TEXT_SP
            gravity = Gravity.CENTER
            setPadding(dp(GAP_DP), 0, dp(GAP_DP), dp(GAP_DP))
        }

    private fun button(
        text: Int,
        color: Int,
        onClick: () -> Unit,
    ) = TextView(service).apply {
        setText(text)
        setTextColor(if (color == SIGNAL) Color.BLACK else Color.WHITE)
        textSize = TEXT_SP
        gravity = Gravity.CENTER
        minWidth = dp(BUTTON_DP * 2)
        background = rounded(color)
        setOnClickListener { onClick() }
    }

    private fun rounded(color: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(CORNER_DP).toFloat()
        }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()
}
