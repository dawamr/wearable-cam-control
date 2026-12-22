package dev.foldcam.remote.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.design.FoldDimens
import dev.foldcam.remote.design.rememberTapGuard
import dev.foldcam.remote.wear.R
import dev.foldcam.remote.wear.ui.state.CaptureMode
import dev.foldcam.remote.wear.ui.state.Feature
import dev.foldcam.remote.wear.ui.state.TimerSetting
import dev.foldcam.remote.wear.ui.state.Viewfinder
import dev.foldcam.remote.wear.ui.state.WatchAction
import dev.foldcam.remote.wear.ui.state.lowBattery

// Semua ukuran dihitung dari tepi layar, jadi ikut di jam yang lebih besar.
private val STATUS_CENTER = 12.dp
private val MODE_CENTER = 33.dp
private val PILL_WIDTH = 86.dp
private val PILL_HEIGHT = 24.dp
private val EDGE = 6.dp
private val BELOW_CENTER = 18.dp
private const val SECONDS_PER_MINUTE = 60

/** Baris di puncak layar setinggi target sentuh, dengan pusat isinya di [center] dari tepi. */
private fun Modifier.topRow(center: Dp) = offset(y = center - FoldDimens.SideButton / 2)

/** Semua kontrol viewfinder: status dan mode di atas, zoom di jam 9, timer di jam 3, shutter di bawah. */
@Composable
fun BoxScope.ViewfinderControls(
    view: Viewfinder,
    act: (WatchAction) -> Unit,
    onOpenScenes: () -> Unit,
) {
    val recording = view.recordingSeconds
    // Tekan lama membuka daftar scene (hanya debug); di bawah target mode.
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .size(FoldDimens.SideButton)
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onOpenScenes() }) },
    )
    if (recording != null) {
        RecPill(recording, Modifier.align(Alignment.TopCenter).topRow(MODE_CENTER))
    } else if (Feature.MODE in view.features) {
        ModePill(view, act, Modifier.align(Alignment.TopCenter).topRow(MODE_CENTER))
    }
    TopStatus(view, Modifier.align(Alignment.TopCenter).topRow(STATUS_CENTER))
    if (Feature.LENS in view.features) {
        ZoomButton(view, act, Modifier.align(Alignment.CenterStart).padding(start = EDGE).offset(y = BELOW_CENTER))
    }
    if (Feature.TIMER in view.features && recording == null) {
        TimerButton(view, act, Modifier.align(Alignment.CenterEnd).padding(end = EDGE).offset(y = BELOW_CENTER))
    }
    val guard = rememberTapGuard(recording != null)
    // Selagi mode diganti shutter menunggu HP membuktikannya.
    val ready = view.cameraOpen && view.mode != CaptureMode.OTHER && view.shownMode == view.mode
    ShutterButton(
        recording != null,
        view.shownMode == CaptureMode.VIDEO,
        ready,
        { guard { act(WatchAction.Shutter) } },
        Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
    )
}

@Composable
private fun TopStatus(
    view: Viewfinder,
    modifier: Modifier,
) {
    Box(modifier.size(FoldDimens.SideButton), contentAlignment = Alignment.Center) {
        val low = view.lowBattery
        if (low == null) {
            TransportIcon(view.transport)
        } else {
            Text(
                stringResource(R.string.phone_battery, low),
                color = FoldColors.Amber,
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.background(Scrim, CircleShape).padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
private fun RecPill(
    seconds: Int,
    modifier: Modifier,
) {
    Box(modifier.size(PILL_WIDTH, FoldDimens.SideButton), contentAlignment = Alignment.Center) {
        val time = "%02d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
        Box(Modifier.background(Scrim, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp)) {
            Text(
                "● " + stringResource(R.string.recording_pill, time),
                color = FoldColors.Rec,
                style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Pill berisi nama mode; separuh kiri mundur, separuh kanan maju, masing-masing selebar target sentuh. */
@Composable
private fun ModePill(
    view: Viewfinder,
    act: (WatchAction) -> Unit,
    modifier: Modifier,
) {
    val name =
        stringResource(
            when (view.shownMode) {
                CaptureMode.PHOTO -> R.string.mode_photo
                CaptureMode.VIDEO -> R.string.mode_video
                CaptureMode.PORTRAIT -> R.string.mode_portrait
                CaptureMode.OTHER -> R.string.mode_other
            },
        )
    val enabled = view.cameraOpen
    Box(modifier.size(FoldDimens.SideButton * 2, FoldDimens.SideButton), contentAlignment = Alignment.Center) {
        Row(
            Modifier.size(PILL_WIDTH, PILL_HEIGHT).clip(CircleShape).background(Scrim).padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            val arrow = Modifier.size(16.dp).alpha(if (enabled) 1f else 0.35f)
            Icon(R.drawable.ic_chevron_left, FoldColors.Muted, arrow)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    name,
                    color = FoldColors.Text,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Icon(R.drawable.ic_chevron_right, FoldColors.Muted, arrow)
        }
        Row(Modifier.fillMaxWidth()) {
            ModeArrow(stringResource(R.string.previous_mode), enabled) { act(WatchAction.PreviousMode) }
            ModeArrow(stringResource(R.string.next_mode), enabled) { act(WatchAction.NextMode) }
        }
    }
}

@Composable
private fun ModeArrow(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(FoldDimens.SideButton)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun ZoomButton(
    view: Viewfinder,
    act: (WatchAction) -> Unit,
    modifier: Modifier,
) {
    SideButton(
        stringResource(R.string.zoom_label, view.shownLens),
        view.cameraOpen && view.lenses.size > 1,
        { act(WatchAction.NextLens) },
        modifier,
    ) {
        SideText(view.shownLens)
    }
}

@Composable
private fun TimerButton(
    view: Viewfinder,
    act: (WatchAction) -> Unit,
    modifier: Modifier,
) {
    val off = view.timer == TimerSetting.OFF
    val label =
        if (off) {
            stringResource(R.string.timer_label_off)
        } else {
            stringResource(R.string.timer_label_on, view.timer.seconds)
        }
    SideButton(label, true, { act(WatchAction.CycleTimer) }, modifier) {
        Icon(
            if (off) R.drawable.ic_timer_off else R.drawable.ic_timer,
            if (off) FoldColors.Text else FoldColors.Amber,
            Modifier.size(if (off) 22.dp else 18.dp),
        )
        if (!off) SideText(stringResource(R.string.timer_seconds, view.timer.seconds), FoldColors.Amber, 10.sp)
    }
}
