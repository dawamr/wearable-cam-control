package dev.wearcam.remote.wear.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.wearcam.remote.design.StateRing
import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.design.WearCamDimens
import dev.wearcam.remote.wear.R
import dev.wearcam.remote.wear.ui.state.LinkProblem
import dev.wearcam.remote.wear.ui.state.WatchUiState
import kotlinx.coroutines.delay

private const val DIM = 0.72f
private const val SPIN_ARC = 0.24f
private const val DOUBLE_BUZZ_GAP_MS = 150L

/** Layar di luar viewfinder: konten di tengah, dalam 82% diameter. */
@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxSize(SAFE_FRACTION),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            content()
        }
    }
}

private const val SAFE_FRACTION = 0.82f

@Composable
private fun Title(text: String) =
    Text(text, color = WearCamColors.Text, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)

@Composable
private fun Body(
    text: String,
    color: Color = WearCamColors.Muted,
) = Text(text, color = color, style = TextStyle(fontSize = 12.sp), textAlign = TextAlign.Center)

@Composable
private fun ActionButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .heightIn(min = WearCamDimens.SideButton)
            .widthIn(min = 64.dp)
            .clip(CircleShape)
            .background(if (primary) WearCamColors.Signal else WearCamColors.Panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (primary) Color.Black else WearCamColors.Text,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun UnpairedScreen(onSearch: () -> Unit) {
    Centered {
        Title(stringResource(R.string.unpaired_title))
        Body(stringResource(R.string.unpaired_body))
        ActionButton(stringResource(R.string.search_again), true, onSearch)
    }
}

@Composable
fun PairingScreen(
    screen: WatchUiState.Pairing,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Centered {
        Title(stringResource(if (screen.waiting) R.string.pairing_waiting else R.string.pairing_title))
        Text(
            screen.code.chunked(screen.code.length / 2).joinToString(" "),
            color = WearCamColors.Text,
            style = TextStyle(fontSize = 28.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(stringResource(R.string.cancel), false, onCancel)
            if (!screen.waiting) ActionButton(stringResource(R.string.pairing_confirm), true, onConfirm)
        }
    }
}

/** Cincin berputar: sedang mencari HP, preview belum berjalan. */
@Composable
private fun Searching() = StateRing(WearCamColors.Signal, SPIN_ARC, spinning = true)

@Composable
fun ConnectingScreen(transport: TransportKind) {
    Searching()
    Centered {
        Body(stringResource(R.string.connecting, transportName(transport)))
    }
}

private fun LinkProblem.message() =
    when (this) {
        LinkProblem.LINK_LOST -> R.string.disconnected_body
        LinkProblem.CONNECT_FAILED -> R.string.disconnected_failed
        LinkProblem.SESSION_ENDED -> R.string.disconnected_ended
        LinkProblem.UPDATE_NEEDED -> R.string.disconnected_update
    }

@Composable
fun DisconnectedScreen(
    problem: LinkProblem,
    shotUnconfirmed: Boolean,
    retrying: Boolean,
    recording: Boolean,
    recordingUnconfirmed: Boolean,
    onReconnect: () -> Unit,
) {
    val host = LocalView.current
    LaunchedEffect(Unit) {
        repeat(2) {
            host.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            delay(DOUBLE_BUZZ_GAP_MS)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = DIM)))
    if (retrying) Searching()
    Centered {
        Title(stringResource(R.string.disconnected_title))
        Body(stringResource(problem.message()))
        when {
            recordingUnconfirmed -> Body(stringResource(R.string.check_recording))
            recording -> Body(stringResource(R.string.phone_still_recording), WearCamColors.Rec)
        }
        if (shotUnconfirmed) Body(stringResource(R.string.shot_unconfirmed))
        if (retrying) Body(stringResource(R.string.retrying))
        ActionButton(stringResource(R.string.reconnect), true, onReconnect)
    }
}
