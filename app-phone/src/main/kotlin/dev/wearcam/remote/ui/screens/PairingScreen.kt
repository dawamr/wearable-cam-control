package dev.wearcam.remote.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import dev.wearcam.remote.R
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.ui.state.PhoneScreen

/** Tempat kode sebelum ada jam yang meminta. */
private const val NO_CODE = "•••  •••"

@Composable
fun PairingScreen(
    screen: PhoneScreen.Pairing,
    onPair: () -> Unit,
    onSearchAgain: () -> Unit,
) {
    val expired = screen.secondsLeft == 0
    Page(
        stringResource(R.string.pairing_title),
        bottom = {
            if (screen.bluetoothOff) {
                PrimaryButton(stringResource(R.string.turn_on_bluetooth), onSearchAgain)
            } else {
                PrimaryButton(
                    stringResource(if (screen.waiting) R.string.pair_waiting else R.string.pair),
                    onPair,
                    enabled = !expired && !screen.waiting && screen.watchName != null,
                )
                SecondaryButton(stringResource(R.string.search_again), onSearchAgain)
            }
        },
    ) {
        if (screen.bluetoothOff) Note(stringResource(R.string.pairing_bluetooth_off)) else Code(screen, expired)
    }
}

@Composable
private fun Code(
    screen: PhoneScreen.Pairing,
    expired: Boolean,
) {
    Note(stringResource(R.string.pairing_body))
    Text(
        screen.code?.let { it.chunked(it.length / 2).joinToString("  ") } ?: NO_CODE,
        modifier = Modifier.fillMaxWidth(),
        fontSize = 48.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        color = if (expired || screen.code == null) WearCamColors.Muted else WearCamColors.Text,
        maxLines = 1,
    )
    Note(
        if (expired) {
            stringResource(R.string.code_expired)
        } else {
            stringResource(R.string.code_expires, screen.secondsLeft)
        },
    )
    Card {
        Text(
            screen.watchName?.let { stringResource(R.string.watch_found, it) }
                ?: stringResource(R.string.watch_searching),
            color = WearCamColors.Text,
        )
    }
}
