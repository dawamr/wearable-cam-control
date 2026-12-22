package dev.foldcam.remote.ui

import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.foldcam.remote.BuildConfig
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.ui.screens.CalibrationScreen
import dev.foldcam.remote.ui.screens.OnboardingScreen
import dev.foldcam.remote.ui.screens.Page
import dev.foldcam.remote.ui.screens.PairingScreen
import dev.foldcam.remote.ui.screens.SecondaryButton
import dev.foldcam.remote.ui.screens.SessionScreen
import dev.foldcam.remote.ui.state.FakePhoneSource
import dev.foldcam.remote.ui.state.PhoneAction
import dev.foldcam.remote.ui.state.PhoneScreen
import dev.foldcam.remote.ui.state.PhoneSource
import dev.foldcam.remote.ui.state.PhoneUiState
import dev.foldcam.remote.ui.state.phoneScenes

class PhoneViewModel : ViewModel() {
    private var source: PhoneSource? = null

    fun source(
        scene: String?,
        foldable: Boolean,
    ): PhoneSource {
        val scenes = phoneScenes(foldable)
        return source ?: FakePhoneSource(viewModelScope, scenes[scene] ?: scenes.getValue("onboarding")).also { source = it }
    }

    fun open(state: PhoneUiState) {
        source = FakePhoneSource(viewModelScope, state)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Aplikasi selalu gelap, jadi ikon status harus terang.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val model = ViewModelProvider(this)[PhoneViewModel::class.java]
        val scene = intent.getStringExtra("scene")
        val foldable = packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
        setContent {
            FoldCamTheme {
                var picking by remember { mutableStateOf(false) }
                var generation by remember { mutableStateOf(0) }
                val source = remember(generation) { model.source(scene, foldable) }
                val state by source.state.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize().background(FoldColors.Black)) {
                    if (picking) {
                        ScenePicker(foldable) {
                            model.open(it)
                            generation++
                            picking = false
                        }
                    } else {
                        PhoneContent(state, source::dispatch)
                        if (BuildConfig.DEBUG) {
                            TextButton({ picking = true }, Modifier.align(Alignment.TopEnd).safeDrawingPadding()) {
                                Text("debug")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneContent(
    state: PhoneUiState,
    act: (PhoneAction) -> Unit,
) {
    when (val screen = state.screen) {
        is PhoneScreen.Onboarding -> OnboardingScreen(screen) { act(PhoneAction.GrantStep) }
        is PhoneScreen.Pairing -> PairingScreen(screen, { act(PhoneAction.Pair) }, { act(PhoneAction.SearchAgain) })
        is PhoneScreen.SessionPanel ->
            SessionScreen(
                screen.session,
                { act(PhoneAction.StartSession) },
                { act(PhoneAction.EndSession) },
                { act(PhoneAction.OpenCalibration) },
            )
        is PhoneScreen.Calibrate -> CalibrationScreen(screen.calibration, act)
    }
}

@Composable
private fun ScenePicker(
    foldable: Boolean,
    onPick: (PhoneUiState) -> Unit,
) {
    Page("Scene") {
        phoneScenes(foldable).forEach { (name, state) -> SecondaryButton(name) { onPick(state) } }
    }
}
