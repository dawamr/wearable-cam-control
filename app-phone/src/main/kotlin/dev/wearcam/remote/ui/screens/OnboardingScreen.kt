package dev.wearcam.remote.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.wearcam.remote.R
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.ui.state.PhoneScreen
import dev.wearcam.remote.ui.state.Step

private class StepLook(
    val icon: Int,
    val name: Int,
    val why: Int,
    val button: Int,
)

private fun Step.look(): StepLook =
    when (this) {
        // Hanya penjelasan: izin rekam layar diminta lagi tiap sesi.
        Step.SCREEN_CAPTURE ->
            StepLook(R.drawable.ic_cast, R.string.step_capture, R.string.step_capture_why, R.string.continue_step)
        Step.ACCESSIBILITY ->
            StepLook(
                R.drawable.ic_accessibility_new,
                R.string.step_accessibility,
                R.string.step_accessibility_why,
                R.string.agree_open_settings,
            )
        Step.NOTIFICATIONS ->
            StepLook(R.drawable.ic_notifications, R.string.step_notifications, R.string.step_notifications_why, R.string.allow)
        Step.BLUETOOTH ->
            StepLook(R.drawable.ic_bluetooth, R.string.step_bluetooth, R.string.step_bluetooth_why, R.string.allow)
        Step.BACKGROUND ->
            StepLook(R.drawable.ic_battery_android_full, R.string.step_background, R.string.step_background_why, R.string.allow)
    }

/** Satu izin per layar. */
@Composable
fun OnboardingScreen(
    screen: PhoneScreen.Onboarding,
    onGrant: () -> Unit,
    onSkip: () -> Unit,
) {
    val look = screen.step.look()
    Page(
        null,
        bottom = {
            PrimaryButton(stringResource(look.button), onGrant)
            if (screen.step.skippable) SecondaryButton(stringResource(R.string.skip_step), onSkip)
        },
    ) {
        Progress(screen)
        Text(
            stringResource(R.string.step_counter, screen.step.ordinal + 1, Step.entries.size),
            fontSize = 13.sp,
            color = WearCamColors.Muted,
        )
        Image(
            painterResource(look.icon),
            contentDescription = null,
            modifier = Modifier.padding(top = 24.dp).size(56.dp),
            colorFilter = ColorFilter.tint(WearCamColors.Text),
        )
        Text(stringResource(look.name), fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = WearCamColors.Text)
        Note(stringResource(look.why))
        if (screen.step == Step.entries.first()) Note(stringResource(R.string.local_only))
    }
}

/** Satu ruas per izin; terisi bila sudah diberikan atau sedang diminta. */
@Composable
private fun Progress(screen: PhoneScreen.Onboarding) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Step.entries.forEach { step ->
            val filled = step == screen.step || step in screen.granted
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(if (filled) WearCamColors.Signal else WearCamColors.Panel),
            )
        }
    }
}
