package dev.wearcam.remote.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.wear.R
import dev.wearcam.remote.wear.ui.state.Viewfinder

private const val DIM = 0.72f

/** Kamera tidak bisa dipakai: satu pesan, tanpa tombol yang mati. Rekaman yang belum dibantah tetap tampil. */
@Composable
fun BlockedOverlay(view: Viewfinder) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = DIM))) {
        TopStatus(view, Modifier.align(Alignment.TopCenter).topRow(STATUS_CENTER))
        view.recordingSeconds?.let { RecPill(it, Modifier.align(Alignment.TopCenter).topRow(MODE_CENTER)) }
        Column(
            Modifier.align(Alignment.Center).widthIn(max = 150.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(R.drawable.ic_no_photography, WearCamColors.Amber, Modifier.size(36.dp))
            Text(
                stringResource(if (view.serviceOff) R.string.fail_service_off else R.string.fail_camera),
                color = WearCamColors.Text,
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
        }
    }
}
