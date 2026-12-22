package dev.foldcam.remote.wear.ui.screens

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.design.FoldDimens
import dev.foldcam.remote.design.StateRing
import dev.foldcam.remote.design.rememberTapGuard
import dev.foldcam.remote.wear.R
import dev.foldcam.remote.wear.ui.state.CaptureMode
import dev.foldcam.remote.wear.ui.state.FailReason
import dev.foldcam.remote.wear.ui.state.ShotFeedback
import dev.foldcam.remote.wear.ui.state.Viewfinder
import dev.foldcam.remote.wear.ui.state.WatchAction
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val SWIPE_DP = 40
private const val ROTARY_STEP = 48f
private const val FOCUS_MS = 1_200L
private const val FLASH_MS = 380
private const val SECOND_MS = 1_000
private const val COUNTDOWN_DIM = 0.35f
private val CHECK_SIZE = 44.dp
private val CHECK_CENTER = 86.dp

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
        focusAt?.let { FocusBracket(it, Modifier.fillMaxSize()) }
        // Tekan lama membuka daftar scene (hanya debug); di bawah semua kontrol.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .size(FoldDimens.SideButton)
                .pointerInput(Unit) { detectTapGestures(onLongPress = { onOpenScenes() }) },
        )
        val countdown = view.countdown
        when {
            !view.cameraOpen -> BlockedOverlay(view)
            countdown != null -> {
                val guard = rememberTapGuard(Unit, guardAppearance = true)
                Countdown(countdown, view.timer.seconds) { guard { act(WatchAction.CancelCountdown) } }
            }
            else -> ViewfinderControls(view, act)
        }
        if (view.recordingSeconds != null) StateRing(FoldColors.Rec)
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
private fun Countdown(
    seconds: Int,
    total: Int,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    val whole = total.coerceAtLeast(1).toFloat()
    val left = remember { Animatable(seconds / whole) }
    // Cincin menyusut mulus selama satu detik yang sedang dihitung.
    LaunchedEffect(seconds) {
        left.snapTo(seconds / whole)
        left.animateTo((seconds - 1) / whole, tween(SECOND_MS, easing = LinearEasing))
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = COUNTDOWN_DIM)).clickable(onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        StateRing(FoldColors.Signal, left.value)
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
    if (shot is ShotFeedback.Taken && view.cameraOpen) TakenCheck()
    // Kamera yang tertutup sudah menjelaskan kegagalan apa pun di layarnya sendiri.
    if (shot is ShotFeedback.Failed && view.cameraOpen) Notice(stringResource(shot.reason.message()), FoldColors.Amber)
}

@Composable
private fun TakenCheck() {
    Box(Modifier.fillMaxSize().padding(top = CHECK_CENTER - CHECK_SIZE / 2), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.size(CHECK_SIZE).background(FoldColors.Live, CircleShape), contentAlignment = Alignment.Center) {
            Icon(R.drawable.ic_check, Color.Black, Modifier.size(30.dp), stringResource(R.string.shot_taken))
        }
    }
}

private fun FailReason.message() =
    when (this) {
        FailReason.NO_REPLY -> R.string.fail_no_reply
        FailReason.CAMERA_NOT_FOREGROUND -> R.string.fail_camera
        FailReason.PRESS_FAILED -> R.string.fail_press
        FailReason.NOT_CHANGED -> R.string.fail_not_changed
        FailReason.SERVICE_OFF -> R.string.fail_service_off
        FailReason.CALIBRATING -> R.string.fail_calibrating
        FailReason.COVERED -> R.string.fail_covered
        FailReason.LENS_HIDDEN -> R.string.fail_lens_hidden
    }

@Composable
private fun Notice(
    message: String,
    color: Color,
) {
    // Di bawah pill mode: dua baris pun tidak menutup tombol samping.
    Box(Modifier.fillMaxSize().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) {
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
