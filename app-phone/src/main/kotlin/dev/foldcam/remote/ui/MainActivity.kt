package dev.foldcam.remote.ui

import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dev.foldcam.remote.BuildConfig
import dev.foldcam.remote.R
import dev.foldcam.remote.camera.CameraController
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.session.CalibrationStore
import dev.foldcam.remote.session.Permissions
import dev.foldcam.remote.session.PhoneEffects
import dev.foldcam.remote.session.RealPhoneSource
import dev.foldcam.remote.session.SessionManager
import dev.foldcam.remote.session.SessionService
import dev.foldcam.remote.session.WatchRegistry
import dev.foldcam.remote.session.bluetoothPairing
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
import dev.foldcam.remote.ui.state.Step
import dev.foldcam.remote.ui.state.phoneScenes
import javax.inject.Inject

/** Yang dibutuhkan sumber data asli. */
data class PhoneDependencies(
    val sessions: SessionManager,
    val watches: WatchRegistry,
    val calibration: CalibrationStore,
)

class PhoneViewModel : ViewModel() {
    private var source: PhoneSource? = null

    /** Data asli, kecuali diminta membuka satu keadaan lewat `--es scene`. */
    fun source(
        scene: String?,
        foldable: Boolean,
        deps: PhoneDependencies,
        app: Context,
    ): PhoneSource =
        source ?: (
            phoneScenes(foldable)[scene]?.let { FakePhoneSource(viewModelScope, it) }
                ?: RealPhoneSource(viewModelScope, deps.sessions.state, foldable, deps.watches, deps.calibration) {
                    bluetoothPairing(app, it)
                }
        ).also { source = it }

    fun open(state: PhoneUiState) {
        source = FakePhoneSource(viewModelScope, state)
    }
}

/** Membuka aplikasi kamera bawaan; false (dengan pemberitahuan) bila tidak ada. */
private fun Context.openCameraApp(): Boolean =
    try {
        startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_camera_app, Toast.LENGTH_LONG).show()
        false
    }

@AndroidEntryPoint
class MainActivity :
    ComponentActivity(),
    PhoneEffects {
    @Inject
    lateinit var sessions: SessionManager

    @Inject
    lateinit var watches: WatchRegistry

    @Inject
    lateinit var calibrations: CalibrationStore

    private val permissions by lazy { Permissions(this, ::readPermissions) }
    private var real: RealPhoneSource? = null
    private val consent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) SessionService.start(this, result.resultCode, data)
        }

    private val enableBluetooth =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) askCapture()
        }

    // Cadangan bila kabar Bluetooth menyala tidak sampai; tidak berbuat apa-apa bila pairing sudah terbuka lagi.
    private val enableForPairing =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) real?.dispatch(PhoneAction.BluetoothChanged(on = true))
        }

    /** Pairing mengikuti Bluetooth selama Activity terlihat. */
    private val bluetooth = BluetoothFollower(this) { on -> real?.dispatch(PhoneAction.BluetoothChanged(on)) }

    override fun grant(step: Step) = permissions.grant(step)

    override fun startPairing() {
        if (!bluetoothOn()) {
            enableForPairing.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }

    /** Jam memulai lewat Bluetooth, jadi nyalakan dulu sebelum meminta rekam layar. */
    override fun startSession() {
        if (bluetoothOn()) {
            askCapture()
        } else {
            enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }

    private fun askCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        // API 34+: hanya "seluruh layar", karena mode satu aplikasi menyembunyikan preview kamera.
        val intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                manager.createScreenCaptureIntent()
            }
        consent.launch(intent)
    }

    override fun endSession() = SessionService.stop(this)

    override fun openCamera() {
        openCameraApp()
    }

    override fun calibrate() {
        if (!openCameraApp()) return
        // Hasilnya datang sesudah Activity ini tertutup kamera, jadi yang menyimpan bukan Activity.
        val store = calibrations
        CameraController.calibrate { point -> point?.let(store::save) }
    }

    override fun onResume() {
        super.onResume()
        readPermissions()
    }

    private fun readPermissions() {
        real?.dispatch(PhoneAction.PermissionsRead(permissions.granted()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Aplikasi selalu gelap, jadi ikon status harus terang.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val model = ViewModelProvider(this)[PhoneViewModel::class.java]
        val scene = intent.getStringExtra("scene")
        val foldable = packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
        // Peluncur izin harus terdaftar sebelum Activity dimulai.
        permissions.hashCode()
        val deps = PhoneDependencies(sessions, watches, calibrations)
        real = model.source(scene, foldable, deps, applicationContext) as? RealPhoneSource
        real?.effects = this
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                // Melipat HP membuat ulang Activity; pairing yang sedang jalan jangan diputus karenanya.
                when (event) {
                    // visible(true) dulu: keadaan Bluetooth yang dibaca sesudahnya berlaku untuk layar ini.
                    Lifecycle.Event.ON_START -> {
                        real?.visible(true)
                        bluetooth.start()
                    }
                    Lifecycle.Event.ON_STOP -> {
                        bluetooth.stop()
                        if (!isChangingConfigurations) real?.visible(false)
                    }
                    Lifecycle.Event.ON_DESTROY -> real?.let { if (it.effects === this) it.effects = null }
                    else -> Unit
                }
            },
        )
        setContent {
            FoldCamTheme {
                var picking by remember { mutableStateOf(false) }
                var generation by remember { mutableStateOf(0) }
                val source = remember(generation) { model.source(scene, foldable, deps, applicationContext) }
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
        PhoneScreen.SessionPanel -> SessionScreen(state, act)
        is PhoneScreen.Calibrate -> CalibrationScreen(screen.calibrated, act)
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
