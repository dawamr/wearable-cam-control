package dev.foldcam.remote.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.foldcam.remote.R
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.design.FoldDimens
import dev.foldcam.remote.ui.state.Calibration
import dev.foldcam.remote.ui.state.Marker
import dev.foldcam.remote.ui.state.PhoneAction
import dev.foldcam.remote.ui.state.Posture
import java.util.Locale

private const val CAMERA_RATIO = 0.6f
private const val CANVAS_HEIGHT = 0.7f
private val markerSize = 48.dp

@Composable
private fun Marker.label(): String =
    when (id) {
        "shutter" -> stringResource(R.string.marker_shutter)
        "photo" -> stringResource(R.string.marker_photo)
        "video" -> stringResource(R.string.marker_video)
        "portrait" -> stringResource(R.string.marker_portrait)
        else -> stringResource(R.string.marker_lens, id)
    }

@Composable
fun CalibrationScreen(
    calibration: Calibration,
    act: (PhoneAction) -> Unit,
) {
    BackHandler { act(PhoneAction.Back) }
    Page(stringResource(R.string.calibration_title)) {
        Note(stringResource(R.string.calibration_body))
        calibration.posture?.let { selected ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Posture.entries.forEach {
                    FilterChip(
                        selected = it == selected,
                        onClick = { act(PhoneAction.SelectPosture(it)) },
                        label = { Text(stringResource(it.label())) },
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CameraCanvas(calibration.markers, act) }
        calibration.markers.forEachIndexed { index, marker ->
            Text(
                "%d  %s  %.2f · %.2f".format(Locale.ROOT, index + 1, marker.label(), marker.x, marker.y),
                fontFamily = FontFamily.Monospace,
                color = FoldColors.Muted,
            )
        }
        PrimaryButton(stringResource(R.string.save), { act(PhoneAction.SaveCalibration) })
        SecondaryButton(stringResource(R.string.back), { act(PhoneAction.Back) })
    }
}

@Composable
private fun CameraCanvas(
    markers: List<Marker>,
    act: (PhoneAction) -> Unit,
) {
    // Di layar dalam yang hampir persegi, lebar penuh membuat kanvas lebih tinggi dari layar.
    val maxWidth = (LocalConfiguration.current.screenHeightDp * CANVAS_HEIGHT * CAMERA_RATIO).dp
    BoxWithConstraints(
        Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .aspectRatio(CAMERA_RATIO)
            .clip(RoundedCornerShape(FoldDimens.Corner))
            .background(FoldColors.Panel),
    ) {
        Text(stringResource(R.string.camera_placeholder), Modifier.align(Alignment.Center).padding(16.dp), FoldColors.Muted)
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val half = with(LocalDensity.current) { markerSize.toPx() } / 2
        markers.forEachIndexed { index, marker ->
            val latest by rememberUpdatedState(marker)
            Box(
                Modifier
                    .offset {
                        androidx.compose.ui.unit.IntOffset(
                            (marker.x * width - half).toInt(),
                            (marker.y * height - half).toInt(),
                        )
                    }.size(markerSize)
                    .clip(CircleShape)
                    .background(FoldColors.Signal.copy(alpha = 0.9f))
                    .pointerInput(marker.id, width, height) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            act(PhoneAction.MoveMarker(latest.id, latest.x + drag.x / width, latest.y + drag.y / height))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("${index + 1}", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}
