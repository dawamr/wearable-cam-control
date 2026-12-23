package dev.wearcam.remote.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import dev.wearcam.remote.R
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.ui.state.PhoneAction

/** Status kalibrasi shutter; titiknya sendiri dipilih di atas aplikasi kamera. */
@Composable
fun CalibrationScreen(
    calibrated: Boolean,
    act: (PhoneAction) -> Unit,
) {
    BackHandler { act(PhoneAction.Back) }
    Page(
        stringResource(R.string.calibration_title),
        bottom = {
            PrimaryButton(stringResource(R.string.calibrate), { act(PhoneAction.StartCalibration) })
            if (calibrated) SecondaryButton(stringResource(R.string.clear_calibration)) { act(PhoneAction.ClearCalibration) }
            SecondaryButton(stringResource(R.string.back)) { act(PhoneAction.Back) }
        },
    ) {
        Card {
            Text(
                "● " + stringResource(if (calibrated) R.string.calibration_manual else R.string.calibration_auto),
                color = if (calibrated) WearCamColors.Live else WearCamColors.Text,
                fontWeight = FontWeight.Bold,
            )
            Note(stringResource(R.string.calibration_body))
        }
    }
}
