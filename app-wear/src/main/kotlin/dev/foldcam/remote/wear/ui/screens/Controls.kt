package dev.foldcam.remote.wear.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.design.FoldDimens
import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.wear.R

val Scrim = Color.Black.copy(alpha = 0.65f)

@Composable
fun transportName(transport: TransportKind): String =
    stringResource(if (transport == TransportKind.WIFI) R.string.wifi else R.string.bluetooth)

@Composable
fun Pill(
    text: String,
    dot: Color?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .widthIn(max = 150.dp)
            .clip(CircleShape)
            .background(Scrim)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            text,
            color = dot ?: FoldColors.Text,
            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

@Composable
fun ShutterButton(
    recording: Boolean,
    video: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label =
        stringResource(
            when {
                recording -> R.string.stop_recording
                video -> R.string.start_recording
                else -> R.string.shutter
            },
        )
    Box(
        modifier
            .size(FoldDimens.Shutter)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .border(FoldDimens.ShutterRing, Color.White, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val inner =
            when {
                recording -> Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(FoldColors.Rec)
                video -> Modifier.size(56.dp).clip(CircleShape).background(FoldColors.Rec)
                else -> Modifier.size(56.dp).clip(CircleShape).background(FoldColors.Signal)
            }
        Box(inner)
    }
}

@Composable
fun SideButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(FoldDimens.SideButton)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .background(Scrim)
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1, color = FoldColors.Text)
    }
}

/** Chip kecil dengan target sentuh tetap 48dp. */
@Composable
fun LensChip(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(FoldDimens.SideButton)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Scrim), contentAlignment = Alignment.Center) {
            Text(text, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1, color = FoldColors.Text)
        }
    }
}

@Composable
fun FocusBracket(
    at: Offset,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val half = 18.dp.toPx()
        drawRect(
            FoldColors.Amber,
            topLeft = Offset(at.x - half, at.y - half),
            size =
                androidx.compose.ui.geometry
                    .Size(half * 2, half * 2),
            style = Stroke(2.dp.toPx()),
        )
    }
}

private const val DISABLED_ALPHA = 0.35f
