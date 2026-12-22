package dev.foldcam.remote.camera

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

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

internal class CalibrationButton(
    val text: Int,
    val primary: Boolean,
    val onClick: () -> Unit,
)

/** Cincin di titik ketukan, koordinat relatif terhadap lapisan. */
internal fun FrameLayout.addMarker(
    centerX: Float,
    centerY: Float,
) {
    val size = context.dp(MARKER_DP)
    val marker = View(context)
    marker.background =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setStroke(context.dp(MARKER_RING_DP), SIGNAL)
        }
    marker.x = centerX - size / 2f
    marker.y = centerY - size / 2f
    addView(marker, FrameLayout.LayoutParams(size, size))
}

/** Panel di atas layar: tombol shutter ada di bawah atau di samping. */
internal fun FrameLayout.addPanel(
    title: Int,
    vararg buttons: CalibrationButton,
) {
    val gap = context.dp(GAP_DP)
    val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
    val row = LinearLayout(context)
    buttons.forEach {
        row.addView(context.button(it), LinearLayout.LayoutParams(wrap, context.dp(BUTTON_DP)).apply { marginStart = gap })
    }
    val panel =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = context.rounded(PANEL)
            setPadding(gap, gap, gap, gap)
            // Ketukan di panel bukan letak shutter.
            isClickable = true
            addView(context.label(title))
            addView(row, LinearLayout.LayoutParams(wrap, wrap))
        }
    val place =
        FrameLayout.LayoutParams(wrap, wrap).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            topMargin = context.dp(PANEL_TOP_DP)
        }
    addView(panel, place)
}

private fun Context.label(text: Int) =
    TextView(this).apply {
        setText(text)
        setTextColor(Color.WHITE)
        textSize = TEXT_SP
        gravity = Gravity.CENTER
        setPadding(context.dp(GAP_DP), 0, context.dp(GAP_DP), context.dp(GAP_DP))
    }

private fun Context.button(spec: CalibrationButton) =
    TextView(this).apply {
        setText(spec.text)
        setTextColor(if (spec.primary) Color.BLACK else Color.WHITE)
        textSize = TEXT_SP
        gravity = Gravity.CENTER
        minWidth = context.dp(BUTTON_DP * 2)
        background = context.rounded(if (spec.primary) SIGNAL else SECONDARY)
        setOnClickListener { spec.onClick() }
    }

private fun Context.rounded(color: Int) =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(CORNER_DP).toFloat()
    }

private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
