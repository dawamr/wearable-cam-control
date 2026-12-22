package dev.foldcam.remote.wear.ui.screens

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.design.FoldDimens
import dev.foldcam.remote.design.rememberTapGuard
import dev.foldcam.remote.wear.R
import dev.foldcam.remote.wear.ui.state.CaptureMode
import dev.foldcam.remote.wear.ui.state.FailReason
import dev.foldcam.remote.wear.ui.state.Feature
import dev.foldcam.remote.wear.ui.state.ShotFeedback
import dev.foldcam.remote.wear.ui.state.TimerSetting
import dev.foldcam.remote.wear.ui.state.Viewfinder
import dev.foldcam.remote.wear.ui.state.WatchAction
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val SWIPE_DP = 40
private const val ROTARY_STEP = 48f
private const val FOCUS_MS = 1_200L
private const val FLASH_MS = 380
private const val SECONDS_PER_MINUTE = 60

@Composable
fun ViewfinderScreen(
    view: Viewfinder,
    act: (WatchAction) -> Unit,
    onOpenScenes: () -> Unit,
    /** Bingkai fokus hanya di data palsu: tap-to-focus belum ada. */
    focusFeedback: Boolean,
) {
    Haptics(view)
    if (view.ambient) {
        AmbientScreen(view)
        return
    }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(focusAt) {
        if (focusAt != null) {
            delay(FOCUS_MS)
            focusAt = null
        }
    }
    val onFocus: ((Offset) -> Unit)? = if (focusFeedback) ({ focusAt = it }) else null
    Box(Modifier.fillMaxSize().then(viewfinderInput(act, onFocus))) {
        GridOverlay()
        focusAt?.let { FocusBracket(it, Modifier.fillMaxSize()) }
        TopStatus(view, onOpenScenes, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
        val countdown = view.countdown
        if (countdown != null) {
            val guard = rememberTapGuard(Unit, guardAppearance = true)
            Countdown(countdown) { guard { act(WatchAction.CancelCountdown) } }
        } else {
            BottomControls(view, act)
        }
        ShotOverlay(view)
    }
}

/** Geser mengganti mode, tap menaruh fokus, crown memutar preset lensa. */
@Composable
private fun viewfinderInput(
    act: (WatchAction) -> Unit,
    onFocus: ((Offset) -> Unit)?,
): Modifier {
    val requester = remember { FocusRequester() }
    var turned by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) { requester.requestFocus() }
    return Modifier
        .onRotaryScrollEvent {
            turned += it.verticalScrollPixels
            if (abs(turned) >= ROTARY_STEP) {
                turned = 0f
                act(WatchAction.NextLens)
            }
            true
        }.focusRequester(requester)
        .focusable()
        .pointerInput(onFocus != null) { onFocus?.let { focus -> detectTapGestures { focus(it) } } }
        .pointerInput(Unit) {
            var dragged = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onDragEnd = {
                    if (abs(dragged) > SWIPE_DP.dp.toPx()) {
                        act(if (dragged < 0) WatchAction.NextMode else WatchAction.PreviousMode)
                    }
                },
            ) { _, amount -> dragged += amount }
        }
}

@Composable
private fun TopStatus(
    view: Viewfinder,
    onOpenScenes: () -> Unit,
    modifier: Modifier,
) {
    val recording = view.recordingSeconds
    val debug = modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { onOpenScenes() }) }
    if (recording != null) {
        val time = "%02d:%02d".format(recording / SECONDS_PER_MINUTE, recording % SECONDS_PER_MINUTE)
        Box(debug.background(Scrim, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp)) {
            Text(
                "● " + stringResource(R.string.recording_pill, time),
                color = FoldColors.Rec,
                style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
            )
        }
    } else {
        val text = stringResource(R.string.status_pill, transportName(view.transport), view.fps, view.phoneBattery)
        Pill("● $text", FoldColors.Live, debug)
    }
}

@Composable
private fun BottomControls(
    view: Viewfinder,
    act: (WatchAction) -> Unit,
) {
    val recording = view.recordingSeconds != null
    val timer =
        if (view.timer == TimerSetting.OFF) {
            stringResource(R.string.timer_off)
        } else {
            stringResource(R.string.timer_seconds, view.timer.seconds)
        }
    val mode =
        stringResource(
            when (view.shownMode) {
                CaptureMode.PHOTO -> R.string.mode_photo
                CaptureMode.VIDEO -> R.string.mode_video
                CaptureMode.PORTRAIT -> R.string.mode_portrait
                CaptureMode.OTHER -> R.string.mode_other
            },
        )
    val guard = rememberTapGuard(recording)
    // Selagi mode diganti shutter menunggu HP membuktikannya.
    val ready = view.cameraOpen && view.mode != CaptureMode.OTHER && view.shownMode == view.mode
    Box(Modifier.fillMaxSize()) {
        if (Feature.LENS in view.features) {
            LensChip(
                view.shownLens,
                view.cameraOpen && view.lenses.size > 1,
                { act(WatchAction.NextLens) },
                Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp),
            )
        }
        if (Feature.TIMER in view.features) {
            SideButton(
                timer,
                !recording,
                { act(WatchAction.CycleTimer) },
                Modifier.align(Alignment.BottomCenter).offset(x = (-64).dp).padding(bottom = 34.dp),
            )
        }
        ShutterButton(
            recording,
            view.shownMode == CaptureMode.VIDEO,
            ready,
            { guard { act(WatchAction.Shutter) } },
            Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
        )
        if (Feature.MODE in view.features) {
            SideButton(
                mode,
                view.cameraOpen && !recording,
                { act(WatchAction.NextMode) },
                Modifier.align(Alignment.BottomCenter).offset(x = 64.dp).padding(bottom = 34.dp),
            )
        }
    }
}

@Composable
private fun Countdown(
    seconds: Int,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    Box(Modifier.fillMaxSize().clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$seconds", color = Color.White, style = TextStyle(fontSize = 76.sp, fontWeight = FontWeight.Bold))
            Pill(stringResource(R.string.tap_to_cancel), null)
        }
    }
}

@Composable
private fun ShotOverlay(view: Viewfinder) {
    val shot = view.shot
    val flash = remember { Animatable(0f) }
    LaunchedEffect(shot) {
        if (shot is ShotFeedback.Taken) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(FLASH_MS))
        }
    }
    Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash.value)))
    // Kamera yang tertutup menjelaskan kegagalan apa pun, jadi hanya itu yang disebut.
    if (!view.cameraOpen) {
        Notice(stringResource(if (view.serviceOff) R.string.fail_service_off else R.string.fail_camera), FoldColors.Amber)
        return
    }
    val message =
        when (shot) {
            is ShotFeedback.Taken -> stringResource(R.string.shot_taken)
            is ShotFeedback.Failed ->
                stringResource(
                    when (shot.reason) {
                        FailReason.NO_REPLY -> R.string.fail_no_reply
                        FailReason.CAMERA_NOT_FOREGROUND -> R.string.fail_camera
                        FailReason.PRESS_FAILED -> R.string.fail_press
                        FailReason.NOT_CHANGED -> R.string.fail_not_changed
                        FailReason.SERVICE_OFF -> R.string.fail_service_off
                        FailReason.CALIBRATING -> R.string.fail_calibrating
                        FailReason.COVERED -> R.string.fail_covered
                    },
                )
            is ShotFeedback.Pending, null -> return
        }
    Notice(message, if (shot is ShotFeedback.Taken) null else FoldColors.Amber)
}

@Composable
private fun Notice(
    message: String,
    color: Color?,
) {
    // Tepat di bawah pill status: dua baris pun tidak menutup chip zoom.
    Box(Modifier.fillMaxSize().padding(top = 42.dp), contentAlignment = Alignment.TopCenter) {
        Pill(message, color)
    }
}

@Composable
private fun Haptics(view: Viewfinder) {
    val host = LocalView.current
    LaunchedEffect(view.countdown) {
        view.countdown?.let {
            host.performHapticFeedback(if (it == 1) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK)
        }
    }
    LaunchedEffect(view.shot) {
        when (view.shot) {
            is ShotFeedback.Taken -> host.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            is ShotFeedback.Failed -> host.performHapticFeedback(HapticFeedbackConstants.REJECT)
            is ShotFeedback.Pending, null -> Unit
        }
    }
    LaunchedEffect(view.shownMode, view.shownLens) { host.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    val recording = view.recordingSeconds != null
    var wasRecording by remember { mutableStateOf(recording) }
    LaunchedEffect(recording) {
        if (recording != wasRecording) host.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        wasRecording = recording
    }
}

@Composable
private fun AmbientScreen(view: Viewfinder) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(transportName(view.transport), color = FoldColors.Muted, textAlign = TextAlign.Center)
            Box(Modifier.size(FoldDimens.Shutter).border(2.dp, FoldColors.Muted, CircleShape))
        }
    }
}
