package dev.wearcam.remote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.wearcam.remote.R
import dev.wearcam.remote.design.StateRing
import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.design.WearCamDimens
import dev.wearcam.remote.design.rememberTapGuard
import dev.wearcam.remote.ui.state.Feature
import dev.wearcam.remote.ui.state.PhoneAction
import dev.wearcam.remote.ui.state.PhoneUiState
import dev.wearcam.remote.ui.state.Session
import dev.wearcam.remote.ui.state.SessionPhase

private val DIAL = 224.dp
private val RING = 6.dp
private const val SPIN_ARC = 0.24f
private const val TRACK = 0.25f

/** Satu status dan satu tombol utama; sisanya baris setelan. */
@Composable
fun SessionScreen(
    state: PhoneUiState,
    act: (PhoneAction) -> Unit,
) {
    val watch = state.pairedWatch
    val idle = state.session.phase == SessionPhase.IDLE
    // "Akhiri sesi" muncul di tempat "Mulai sesi", jadi ketuk ganda tidak boleh mengenai keduanya.
    val guard = rememberTapGuard(idle)
    Page(
        stringResource(R.string.app_name),
        bottom = {
            if (idle) {
                PrimaryButton(stringResource(R.string.start_session), { guard { act(PhoneAction.StartSession) } })
            } else {
                PrimaryButton(stringResource(R.string.open_camera), { guard { act(PhoneAction.OpenCamera) } })
                SecondaryButton(stringResource(R.string.end_session)) { guard { act(PhoneAction.EndSession) } }
            }
        },
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            StatusDial(state.session, watch.orEmpty())
        }
        if (Feature.CALIBRATION in state.features) {
            SettingRow(
                stringResource(R.string.calibration),
                stringResource(if (state.calibrated) R.string.calibration_manual else R.string.calibration_auto),
            ) { act(PhoneAction.OpenCalibration) }
        }
        if (state.backgroundSkipped) {
            SettingRow(stringResource(R.string.step_background), stringResource(R.string.not_allowed)) {
                act(PhoneAction.AllowBackground)
            }
        }
        if (watch != null) {
            SettingRow(stringResource(R.string.row_watch), watch) { act(PhoneAction.AskForgetWatch) }
        }
    }
    if (state.askingForget && watch != null) ForgetSheet(watch, endsSession = !idle, act)
}

/** Keadaan sesi sebagai satu lingkaran: cincin, judul, dan satu baris kecil. */
@Composable
fun StatusDial(
    session: Session,
    watchName: String,
) {
    Box(Modifier.size(DIAL).clip(CircleShape).background(WearCamColors.Panel), contentAlignment = Alignment.Center) {
        StateRing(WearCamColors.Muted.copy(alpha = TRACK), width = RING)
        when (session.phase) {
            SessionPhase.IDLE -> StateRing(WearCamColors.Muted, width = RING)
            SessionPhase.CONNECTING, SessionPhase.RECONNECTING ->
                StateRing(WearCamColors.Signal, SPIN_ARC, spinning = true, width = RING)
            SessionPhase.STREAMING -> StateRing(if (session.paused) WearCamColors.Muted else WearCamColors.Live, width = RING)
            SessionPhase.RECORDING -> StateRing(WearCamColors.Rec, width = RING)
        }
        Column(
            Modifier.padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(session.title()),
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                color = WearCamColors.Text,
                textAlign = TextAlign.Center,
            )
            Text(detail(session, watchName), fontSize = 14.sp, color = WearCamColors.Muted, textAlign = TextAlign.Center)
        }
    }
}

internal fun Session.title(): Int =
    when (phase) {
        SessionPhase.IDLE -> R.string.phase_idle
        SessionPhase.CONNECTING -> R.string.phase_connecting
        SessionPhase.STREAMING -> if (paused) R.string.phase_paused else R.string.phase_streaming
        SessionPhase.RECORDING -> R.string.phase_recording
        SessionPhase.RECONNECTING -> R.string.phase_reconnecting
    }

@Composable
private fun detail(
    session: Session,
    watchName: String,
): String =
    when (session.phase) {
        SessionPhase.IDLE -> stringResource(R.string.dial_paired)
        SessionPhase.CONNECTING -> stringResource(R.string.dial_open_watch)
        SessionPhase.STREAMING ->
            if (session.paused) stringResource(R.string.dial_open_camera) else live(session)
        SessionPhase.RECORDING -> live(session)
        SessionPhase.RECONNECTING -> watchName
    }

/** Jalur dan fps preview; kosong selama belum ada yang dilaporkan. */
@Composable
private fun live(session: Session): String {
    val name =
        session.transport?.let {
            stringResource(if (it == TransportKind.WIFI) R.string.wifi else R.string.bluetooth_name)
        }
    val fps = session.fps
    return when {
        name == null -> ""
        fps == null -> name
        else -> stringResource(R.string.dial_live, name, fps)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForgetSheet(
    watch: String,
    endsSession: Boolean,
    act: (PhoneAction) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = { act(PhoneAction.KeepWatch) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = WearCamColors.Panel,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(WearCamDimens.PhonePadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.forget_title, watch),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = WearCamColors.Text,
            )
            Note(stringResource(R.string.forget_body))
            if (endsSession) Note(stringResource(R.string.forget_ends_session))
            PrimaryButton(stringResource(R.string.forget_watch), { act(PhoneAction.ForgetWatch) })
            SecondaryButton(stringResource(R.string.cancel)) { act(PhoneAction.KeepWatch) }
        }
    }
}
