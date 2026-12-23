package dev.wearcam.remote.wear.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.transport.AndroidConnectors
import dev.wearcam.remote.transport.PhoneId
import dev.wearcam.remote.transport.PhoneSelector
import dev.wearcam.remote.wear.BuildConfig
import dev.wearcam.remote.wear.session.AndroidWatchLink
import dev.wearcam.remote.wear.session.DataStorePhoneRegistry
import dev.wearcam.remote.wear.session.RealWatchSource
import dev.wearcam.remote.wear.session.toWatch
import dev.wearcam.remote.wear.ui.screens.ConnectingScreen
import dev.wearcam.remote.wear.ui.screens.DisconnectedScreen
import dev.wearcam.remote.wear.ui.screens.LivePreview
import dev.wearcam.remote.wear.ui.screens.PairingScreen
import dev.wearcam.remote.wear.ui.screens.PreviewSlot
import dev.wearcam.remote.wear.ui.screens.UnpairedScreen
import dev.wearcam.remote.wear.ui.screens.ViewfinderScreen
import dev.wearcam.remote.wear.ui.state.FakeWatchSource
import dev.wearcam.remote.wear.ui.state.WatchAction
import dev.wearcam.remote.wear.ui.state.WatchSource
import dev.wearcam.remote.wear.ui.state.WatchUiState
import dev.wearcam.remote.wear.ui.state.screenHoldMs
import dev.wearcam.remote.wear.ui.state.watchScenes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID

private const val TAG = "WearCam"

class WatchViewModel : ViewModel() {
    private var source: WatchSource? = null

    /** Data asli, kecuali diminta membuka satu scene. */
    fun source(
        scene: String?,
        context: Context,
    ): WatchSource =
        source ?: (
            watchScenes[scene]?.let { FakeWatchSource(viewModelScope, it) }
                ?: real(context.applicationContext)
        ).also { source = it }

    fun open(scene: String) {
        (source as? RealWatchSource)?.close()
        source = FakeWatchSource(viewModelScope, watchScenes.getValue(scene))
    }

    private fun real(context: Context): RealWatchSource {
        val connectors = AndroidConnectors(context)
        val registry = DataStorePhoneRegistry(context)
        // Dibuat saat pertama dipakai: nama Bluetooth baru terbaca sesudah izin diberikan.
        val selector by lazy { PhoneSelector(connectors, registry, watchName(context), connectors::pairingCandidates) }
        val open = { lookForPairing: Boolean ->
            try {
                selector.open(lookForPairing).toWatch(registry)
            } catch (e: IOException) {
                Log.i(TAG, "gagal membuka: ${e.message}")
                throw e
            }
        }
        val upgrade = { phone: PhoneId, host: String ->
            val link = selector.upgrade(phone, host)
            Log.i(TAG, "uji Wi-Fi: ${if (link == null) "gagal" else "tersambung"}")
            link?.let(::AndroidWatchLink)
        }
        val source = RealWatchSource(viewModelScope, open, upgrade, Dispatchers.IO) { UUID.randomUUID().toString() }
        // Jejak perpindahan keadaan untuk uji di perangkat; kode pairing tidak ikut dicatat.
        viewModelScope.launch {
            source.state
                .map { it.summary() }
                .distinctUntilChanged()
                .collect { Log.i(TAG, it) }
        }
        return source
    }

    override fun onCleared() {
        (source as? RealWatchSource)?.close()
    }
}

/** Nama yang tampil di HP: nama Bluetooth jam, sama dengan yang dikenal pengguna. */
@SuppressLint("MissingPermission")
private fun watchName(context: Context): String =
    runCatching {
        context.getSystemService(BluetoothManager::class.java).adapter.name
    }.getOrNull()
        ?: Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
        ?: Build.MODEL

private fun WatchUiState.summary() =
    when (this) {
        is WatchUiState.Ready -> "preview ${view.transport}"
        is WatchUiState.Connecting -> "menyambung"
        is WatchUiState.Disconnected -> "terputus $problem, mencoba=$retrying"
        is WatchUiState.Pairing -> "pairing, menunggu HP=$waiting"
        WatchUiState.Unpaired -> "belum dipasangkan"
    }

class MainActivity : ComponentActivity() {
    private var real: RealWatchSource? = null
    private val bluetooth =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { real?.resume() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = ViewModelProvider(this)[WatchViewModel::class.java]
        val scene = intent.getStringExtra("scene").takeIf { BuildConfig.DEBUG }
        real = model.source(scene, this) as? RealWatchSource
        if (real != null && !permitted()) bluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
        setContent {
            MaterialTheme {
                var picking by remember { mutableStateOf(false) }
                var generation by remember { mutableStateOf(0) }
                val source = remember(generation) { model.source(scene, this@MainActivity) }
                val state by source.state.collectAsStateWithLifecycle()
                val live = source as? RealWatchSource
                // Layar ditahan menyala selama preview tampil, dan sebentar selama kode pairing tampil.
                val hold = state.screenHoldMs
                LaunchedEffect(hold) {
                    if (hold != null) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        delay(hold)
                    }
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                Box(Modifier.fillMaxSize().background(WearCamColors.Black)) {
                    if (picking) {
                        ScenePicker {
                            model.open(it)
                            generation++
                            picking = false
                        }
                    } else {
                        val act = { action: WatchAction ->
                            source.dispatch(action)
                            if (action == WatchAction.Reconnect && !permitted()) {
                                bluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
                            }
                        }
                        WatchScreen(state, act, ::finish, { picking = BuildConfig.DEBUG }, focusFeedback = live == null) {
                            if (live == null) PreviewSlot() else LivePreview(live::setSurface)
                        }
                    }
                }
            }
        }
    }

    // Jam hanya mencoba selama aplikasinya terlihat.
    override fun onStart() {
        super.onStart()
        if (permitted()) real?.resume()
    }

    override fun onStop() {
        real?.pause()
        super.onStop()
    }

    private fun permitted() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
}

@Composable
private fun WatchScreen(
    state: WatchUiState,
    act: (WatchAction) -> Unit,
    onExit: () -> Unit,
    onOpenScenes: () -> Unit,
    focusFeedback: Boolean,
    preview: @Composable () -> Unit,
) {
    // Satu slot preview untuk kedua layar, supaya frame terakhir tetap ada saat sambungan putus.
    if (state is WatchUiState.Ready || state is WatchUiState.Disconnected) {
        Box(Modifier.fillMaxSize()) {
            if ((state as? WatchUiState.Ready)?.view?.ambient != true) preview()
            when (state) {
                is WatchUiState.Ready -> ViewfinderScreen(state.view, act, onOpenScenes, focusFeedback)
                is WatchUiState.Disconnected -> {
                    val recording = state.last.recordingSeconds != null
                    DisconnectedScreen(
                        state.problem,
                        state.shotUnconfirmed,
                        state.retrying,
                        recording,
                        state.recordingUnconfirmed,
                        state.last.cameraOpen,
                    ) { act(WatchAction.Reconnect) }
                }
                else -> Unit
            }
        }
        return
    }
    // Di viewfinder geser berarti ganti mode, jadi swipe-to-dismiss hanya ada di layar lain.
    BasicSwipeToDismissBox(onDismissed = onExit) { isBackground ->
        if (isBackground) return@BasicSwipeToDismissBox
        when (state) {
            WatchUiState.Unpaired -> UnpairedScreen { act(WatchAction.Reconnect) }
            is WatchUiState.Pairing ->
                PairingScreen(state, { act(WatchAction.ConfirmPairing) }, { act(WatchAction.CancelPairing) })
            is WatchUiState.Connecting -> ConnectingScreen(state.transport)
            is WatchUiState.Disconnected, is WatchUiState.Ready -> Unit
        }
    }
}

@Composable
private fun ScenePicker(onPick: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        items(watchScenes.keys.toList()) { name ->
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(name) }, contentAlignment = Alignment.Center) {
                Text(name)
            }
        }
    }
}
