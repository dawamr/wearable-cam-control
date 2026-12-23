package dev.wearcam.remote.wear.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.design.WearCamDimens
import dev.wearcam.remote.wear.R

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
            color = dot ?: WearCamColors.Text,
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
            .size(WearCamDimens.Shutter)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .border(WearCamDimens.ShutterRing, Color.White, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val inner =
            when {
                recording -> Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(WearCamColors.Rec)
                video -> Modifier.size(56.dp).clip(CircleShape).background(WearCamColors.Rec)
                else -> Modifier.size(56.dp).clip(CircleShape).background(WearCamColors.Signal)
            }
        Box(inner)
    }
}

/** Tombol bundar 48dp di tepi layar; [label] dibacakan pembaca layar. */
@Composable
fun SideButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier
            .size(WearCamDimens.SideButton)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .background(Scrim)
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** Teks di dalam tombol samping. */
@Composable
fun SideText(
    text: String,
    color: Color = WearCamColors.Text,
    size: TextUnit = 12.sp,
) = Text(text, color = color, style = TextStyle(fontSize = size, fontWeight = FontWeight.Bold), maxLines = 1)

@Composable
fun Icon(
    drawable: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    label: String? = null,
) = Image(painterResource(drawable), label, modifier, colorFilter = ColorFilter.tint(tint))

/** Wi-Fi hijau, Bluetooth kuning: angka tidak perlu dibaca selagi tidak ada masalah. */
@Composable
fun TransportIcon(
    transport: TransportKind,
    modifier: Modifier = Modifier,
) {
    val wifi = transport == TransportKind.WIFI
    Icon(
        if (wifi) R.drawable.ic_wifi else R.drawable.ic_bluetooth,
        if (wifi) WearCamColors.Live else WearCamColors.Amber,
        modifier.size(16.dp),
        transportName(transport),
    )
}

@Composable
fun FocusBracket(
    at: Offset,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val half = 18.dp.toPx()
        drawRect(
            WearCamColors.Amber,
            topLeft = Offset(at.x - half, at.y - half),
            size =
                androidx.compose.ui.geometry
                    .Size(half * 2, half * 2),
            style = Stroke(2.dp.toPx()),
        )
    }
}

private const val DISABLED_ALPHA = 0.35f
