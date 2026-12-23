package dev.wearcam.remote.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val TURN_MS = 1_000
private const val TURN_DEGREES = 360f
private const val TOP = -90f

/** Cincin di tepi [modifier]; [fraction] 0..1 searah jarum jam dari atas. */
@Composable
fun StateRing(
    color: Color,
    fraction: Float = 1f,
    spinning: Boolean = false,
    width: Dp = 5.dp,
    modifier: Modifier = Modifier,
) {
    // Animasi tanpa akhir hanya dibuat bila memang berputar.
    val turned = if (spinning) turning() else remember { mutableFloatStateOf(0f) }
    Canvas(modifier.fillMaxSize()) {
        val stroke = width.toPx()
        drawArc(
            color,
            startAngle = TOP + turned.value,
            sweepAngle = TURN_DEGREES * fraction.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke, cap = if (fraction < 1f) StrokeCap.Round else StrokeCap.Butt),
        )
    }
}

@Composable
private fun turning(): State<Float> =
    rememberInfiniteTransition(label = "ring").animateFloat(
        initialValue = 0f,
        targetValue = TURN_DEGREES,
        animationSpec = infiniteRepeatable(tween(TURN_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "ring",
    )
