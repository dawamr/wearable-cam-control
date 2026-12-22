package dev.foldcam.remote.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import dev.foldcam.remote.R
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.ui.state.PhoneScreen
import dev.foldcam.remote.ui.state.Step

private fun Step.texts(): Pair<Int, Int> =
    when (this) {
        Step.SCREEN_CAPTURE -> R.string.step_capture to R.string.step_capture_why
        Step.ACCESSIBILITY -> R.string.step_accessibility to R.string.step_accessibility_why
        Step.NOTIFICATIONS -> R.string.step_notifications to R.string.step_notifications_why
        Step.BLUETOOTH -> R.string.step_bluetooth to R.string.step_bluetooth_why
        Step.BACKGROUND -> R.string.step_background to R.string.step_background_why
    }

/** Tempat kode sebelum ada jam yang meminta. */
private const val NO_CODE = "•••  •••"

@Composable
fun OnboardingScreen(
    screen: PhoneScreen.Onboarding,
    onGrant: () -> Unit,
) {
    Page(stringResource(R.string.step_counter, screen.step.ordinal + 1, Step.entries.size)) {
        LinearProgressIndicator(
            progress = { (screen.step.ordinal + 1f) / Step.entries.size },
            modifier = Modifier.fillMaxWidth(),
        )
        Note(stringResource(R.string.local_only))
        Step.entries.forEach { step ->
            val (name, why) = step.texts()
            val granted = step in screen.granted
            val current = step == screen.step
            Card {
                Text(
                    (if (granted) "✓ " else "! ") + stringResource(name),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (granted) FoldColors.Live else FoldColors.Text,
                )
                Text(
                    stringResource(if (granted) R.string.granted else R.string.needed),
                    fontSize = 12.sp,
                    color = FoldColors.Muted,
                )
                if (current) {
                    Note(stringResource(why))
                    PrimaryButton(stringResource(R.string.allow), onGrant)
                }
            }
        }
    }
}

@Composable
fun PairingScreen(
    screen: PhoneScreen.Pairing,
    onPair: () -> Unit,
    onSearchAgain: () -> Unit,
) {
    Page(stringResource(R.string.pairing_title)) {
        val expired = screen.secondsLeft == 0
        Note(stringResource(R.string.pairing_body))
        Text(
            screen.code?.let { it.chunked(it.length / 2).joinToString("  ") } ?: NO_CODE,
            modifier = Modifier.fillMaxWidth(),
            fontSize = 48.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = if (expired || screen.code == null) FoldColors.Muted else FoldColors.Text,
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
                color = FoldColors.Text,
            )
        }
        PrimaryButton(
            stringResource(if (screen.waiting) R.string.pair_waiting else R.string.pair),
            onPair,
            enabled = !expired && !screen.waiting && screen.watchName != null,
        )
        SecondaryButton(stringResource(R.string.search_again), onSearchAgain)
    }
}
