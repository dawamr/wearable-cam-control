package dev.foldcam.remote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.foldcam.remote.R
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.design.FoldDimens
import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.design.rememberTapGuard
import dev.foldcam.remote.ui.state.Posture
import dev.foldcam.remote.ui.state.Session
import dev.foldcam.remote.ui.state.SessionPhase

private const val UNKNOWN = "—"

fun Posture.label(): Int =
    when (this) {
        Posture.CLOSED -> R.string.posture_closed
        Posture.FLEX -> R.string.posture_flex
        Posture.OPEN -> R.string.posture_open
    }

private fun SessionPhase.label(): Int =
    when (this) {
        SessionPhase.IDLE -> R.string.phase_idle
        SessionPhase.CONNECTING -> R.string.phase_connecting
        SessionPhase.STREAMING -> R.string.phase_streaming
        SessionPhase.RECORDING -> R.string.phase_recording
        SessionPhase.RECONNECTING -> R.string.phase_reconnecting
    }

private fun SessionPhase.color() =
    when (this) {
        SessionPhase.IDLE -> FoldColors.Muted
        SessionPhase.STREAMING -> FoldColors.Live
        SessionPhase.RECORDING -> FoldColors.Rec
        SessionPhase.CONNECTING, SessionPhase.RECONNECTING -> FoldColors.Amber
    }

@Composable
fun SessionScreen(
    session: Session,
    watchName: String?,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    onForget: (() -> Unit)?,
    onCalibrate: (() -> Unit)?,
) {
    Page(watchName ?: stringResource(R.string.app_name)) {
        Text("● " + stringResource(session.phase.label()), color = session.phase.color(), fontWeight = FontWeight.Bold)
        val transport =
            session.transport?.let {
                stringResource(if (it == TransportKind.WIFI) R.string.wifi else R.string.bluetooth_name)
            }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(R.string.tile_transport, transport ?: UNKNOWN)
            Tile(R.string.tile_preview, session.fps?.let { stringResource(R.string.fps_value, it) } ?: UNKNOWN)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(R.string.tile_latency, session.latencyMs?.let { stringResource(R.string.ms_value, it) } ?: UNKNOWN)
            session.posture?.let { Tile(R.string.tile_posture, stringResource(it.label())) }
        }
        Card {
            Text("✓ " + stringResource(R.string.camera_row), color = FoldColors.Text, fontWeight = FontWeight.Bold)
            Note(stringResource(R.string.camera_row_why))
        }
        val idle = session.phase == SessionPhase.IDLE
        val guard = rememberTapGuard(idle)
        if (idle) {
            PrimaryButton(stringResource(R.string.start_session), { guard(onStart) })
        } else {
            PrimaryButton(stringResource(R.string.end_session), { guard(onEnd) })
        }
        onCalibrate?.let { SecondaryButton(stringResource(R.string.calibration), it) }
        onForget?.let { SecondaryButton(stringResource(R.string.forget_watch), it) }
    }
}

@Composable
private fun RowScope.Tile(
    label: Int,
    value: String,
) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .clip(RoundedCornerShape(FoldDimens.Corner))
            .background(FoldColors.Panel)
            .padding(16.dp),
    ) {
        Text(stringResource(label), fontSize = 12.sp, color = FoldColors.Muted)
        Text(value, fontSize = 24.sp, fontFamily = FontFamily.Monospace, color = FoldColors.Text)
    }
}
