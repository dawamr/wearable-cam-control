package dev.foldcam.remote.wear.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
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
import dev.foldcam.remote.design.FoldColors
import dev.foldcam.remote.wear.BuildConfig
import dev.foldcam.remote.wear.ui.screens.ConnectingScreen
import dev.foldcam.remote.wear.ui.screens.DisconnectedScreen
import dev.foldcam.remote.wear.ui.screens.PairingScreen
import dev.foldcam.remote.wear.ui.screens.PreviewSlot
import dev.foldcam.remote.wear.ui.screens.UnpairedScreen
import dev.foldcam.remote.wear.ui.screens.ViewfinderScreen
import dev.foldcam.remote.wear.ui.state.FakeWatchSource
import dev.foldcam.remote.wear.ui.state.WatchAction
import dev.foldcam.remote.wear.ui.state.WatchSource
import dev.foldcam.remote.wear.ui.state.WatchUiState
import dev.foldcam.remote.wear.ui.state.watchScenes

class WatchViewModel : ViewModel() {
    private var source: WatchSource? = null

    fun source(scene: String?): WatchSource =
        source ?: FakeWatchSource(viewModelScope, watchScenes[scene] ?: watchScenes.getValue("ready"))
            .also { source = it }

    fun open(scene: String) {
        source = FakeWatchSource(viewModelScope, watchScenes.getValue(scene))
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val model = ViewModelProvider(this)[WatchViewModel::class.java]
        val scene = intent.getStringExtra("scene")
        setContent {
            MaterialTheme {
                var picking by remember { mutableStateOf(false) }
                var generation by remember { mutableStateOf(0) }
                val source = remember(generation) { model.source(scene) }
                val state by source.state.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize().background(FoldColors.Black)) {
                    if (picking) {
                        ScenePicker {
                            model.open(it)
                            generation++
                            picking = false
                        }
                    } else {
                        WatchScreen(state, source::dispatch, ::finish) { picking = BuildConfig.DEBUG }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchScreen(
    state: WatchUiState,
    act: (WatchAction) -> Unit,
    onExit: () -> Unit,
    onOpenScenes: () -> Unit,
) {
    // Satu slot preview untuk kedua layar, supaya frame terakhir tetap ada saat sambungan putus.
    if (state is WatchUiState.Ready || state is WatchUiState.Disconnected) {
        Box(Modifier.fillMaxSize()) {
            if ((state as? WatchUiState.Ready)?.view?.ambient != true) PreviewSlot()
            when (state) {
                is WatchUiState.Ready -> ViewfinderScreen(state.view, act, onOpenScenes)
                is WatchUiState.Disconnected -> DisconnectedScreen(state.problem) { act(WatchAction.Reconnect) }
                else -> Unit
            }
        }
        return
    }
    // Di viewfinder geser berarti ganti mode, jadi swipe-to-dismiss hanya ada di layar lain.
    BasicSwipeToDismissBox(onDismissed = onExit) { isBackground ->
        if (isBackground) return@BasicSwipeToDismissBox
        when (state) {
            WatchUiState.Unpaired -> UnpairedScreen()
            is WatchUiState.Pairing ->
                PairingScreen(state.code, { act(WatchAction.ConfirmPairing) }, { act(WatchAction.CancelPairing) })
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
