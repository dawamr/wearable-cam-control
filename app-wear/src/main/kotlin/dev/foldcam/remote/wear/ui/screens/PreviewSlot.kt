package dev.foldcam.remote.wear.ui.screens

import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

private val sky = listOf(Color(0xFF6FA8BF), Color(0xFFCFE0D2), Color(0xFF7D9A68))
private val hill = Color(0xFF47634C)
private val ground = Color(0xFF39523D)
private val sun = Color(0xFFF6D68A)
private val figure = Color(0xFF1D2B21)

/** Preview sungguhan; [onSurface] menerima null saat permukaannya hilang. */
@Composable
fun LivePreview(
    onSurface: (Surface?) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(
                    object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = onSurface(holder.surface)

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int,
                        ) = Unit

                        override fun surfaceDestroyed(holder: SurfaceHolder) = onSurface(null)
                    },
                )
            }
        },
        modifier = modifier.fillMaxSize(),
    )
}

/** Gambar contoh untuk scene. */
@Composable
fun PreviewSlot(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(sky))
        drawCircle(sun, w * 0.08f, Offset(w * 0.76f, h * 0.23f))
        drawPath(
            Path().apply {
                moveTo(0f, h * 0.65f)
                lineTo(w * 0.26f, h * 0.39f)
                lineTo(w * 0.47f, h * 0.57f)
                lineTo(w * 0.65f, h * 0.43f)
                lineTo(w, h * 0.67f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            },
            hill,
        )
        drawRect(ground, topLeft = Offset(0f, h * 0.79f))
        listOf(0.39f, 0.52f, 0.64f).forEach { x ->
            drawCircle(figure, w * 0.032f, Offset(w * x, h * 0.72f))
            drawLine(figure, Offset(w * x, h * 0.77f), Offset(w * x, h * 0.9f), strokeWidth = w * 0.07f)
        }
    }
}

/** Grid sepertiga; hanya untuk viewfinder, bukan bagian dari gambar. */
@Composable
fun GridOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val grid = Color.White.copy(alpha = 0.3f)
        for (third in 1..2) {
            drawLine(grid, Offset(w * third / 3, 0f), Offset(w * third / 3, h), 1.dp.toPx())
            drawLine(grid, Offset(0f, h * third / 3), Offset(w, h * third / 3), 1.dp.toPx())
        }
    }
}
