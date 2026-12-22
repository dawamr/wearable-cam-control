package dev.foldcam.remote.wear.spike

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Text
import dev.foldcam.remote.protocol.Endpoints
import dev.foldcam.remote.protocol.FrameCodec
import dev.foldcam.remote.protocol.VideoProfile
import dev.foldcam.remote.wear.BuildConfig
import kotlinx.coroutines.delay
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class ViewfinderActivity : ComponentActivity() {
    private var error by mutableStateOf<String?>(null)
    private var stats by mutableStateOf("Menyambung…")
    private var surface: Surface? = null
    private var stream: Thread? = null

    @Volatile
    private var connection: Connection? = null

    private var meter = FpsMeter()
    private val received = AtomicInteger()
    private var shot by mutableStateOf("")
    private var profile by mutableStateOf(VideoProfile.WIFI)
    private val shutter by lazy { ShutterLink(this, ::showShot) }

    private val bluetoothPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { shutter.connect() }

    private val host: String
        get() {
            val preferences = getSharedPreferences("spike", MODE_PRIVATE)
            intent.getStringExtra("host")?.let { preferences.edit().putString("host", it).apply() }
            return preferences.getString("host", "").orEmpty()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (intent.getStringExtra("link") == "bt") profile = VideoProfile.BLUETOOTH
        if (Build.VERSION.SDK_INT >= 31) {
            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            shutter.connect()
        }
        setContent {
            LaunchedEffect(Unit) {
                while (true) {
                    delay(1000)
                    val now = SystemClock.elapsedRealtime()
                    stats = "${meter.currentFps(now)} fps · rata ${"%.1f".format(meter.averageFps(now))}"
                    if (stream?.isAlive == true) Log.i("FoldCamSpike", "$stats · terima ${received.getAndSet(0)}")
                }
            }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(factory = { viewfinder() }, modifier = Modifier.fillMaxSize())
                Column(
                    Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stats, Modifier.background(Color(0x80000000)))
                    CompactButton(onClick = ::switchLink) { Text(if (profile == VideoProfile.WIFI) "Wi-Fi" else "BT") }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(shot, Modifier.background(Color(0x80000000)))
                    Button(onClick = { shutter.press() }) { Text("Foto") }
                }
                error?.let { message ->
                    Column(
                        Modifier.align(Alignment.Center).background(Color(0xCC000000)).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(message)
                        Button(onClick = ::start) { Text("Coba lagi") }
                    }
                }
            }
        }
    }

    private fun showShot(
        message: String,
        success: Boolean?,
    ) {
        runOnUiThread {
            shot = message
            val feedback =
                when (success) {
                    true -> HapticFeedbackConstants.CONFIRM
                    false -> HapticFeedbackConstants.REJECT
                    null -> return@runOnUiThread
                }
            window.decorView.performHapticFeedback(feedback)
        }
    }

    override fun onDestroy() {
        shutter.close()
        super.onDestroy()
    }

    private fun viewfinder() =
        SurfaceView(this).apply {
            holder.addCallback(
                object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        surface = holder.surface
                        start()
                    }

                    override fun surfaceChanged(
                        holder: SurfaceHolder,
                        format: Int,
                        width: Int,
                        height: Int,
                    ) = Unit

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        surface = null
                        stopStream()
                    }
                },
            )
        }

    private fun start() {
        val target = surface ?: return
        stopStream()
        error = null
        meter = FpsMeter()
        val selected = profile
        stream = thread(name = "foldcam-receive") { receive(target, selected) }
    }

    private fun switchLink() {
        profile = if (profile == VideoProfile.WIFI) VideoProfile.BLUETOOTH else VideoProfile.WIFI
        start()
    }

    private fun stopStream() {
        stream?.interrupt()
        connection?.close()
        stream?.join(2_000)
        stream = null
    }

    private fun receive(
        target: Surface,
        profile: VideoProfile,
    ) {
        var decoder: AvcDecoder? = null
        try {
            val active =
                if (profile == VideoProfile.WIFI) {
                    connectWifi(this, host, BuildConfig.SPIKE_TOKEN)
                } else {
                    connectBluetooth(this, Endpoints.VIDEO_UUID, BuildConfig.SPIKE_TOKEN)
                }
            connection = active
            val counter = meter
            val next = AvcDecoder(target, profile.side) { counter.onFrame(SystemClock.elapsedRealtime()) }
            decoder = next
            val buffer = ByteArray(FrameCodec.MAX_PAYLOAD)
            val input = active.input.buffered(65_536)
            while (!Thread.currentThread().isInterrupted) {
                val header = FrameCodec.read(input, buffer) ?: throw IOException("HP menutup sambungan")
                received.incrementAndGet()
                next.decode(buffer, header.payloadLength, header.captureTimestampUs)
            }
        } catch (_: InterruptedException) {
            // Activity berhenti.
        } catch (e: Exception) {
            Log.w("FoldCamSpike", "Stream berhenti", e)
            if (!Thread.currentThread().isInterrupted) error = e.message ?: "Sambungan gagal"
        } finally {
            decoder?.release()
            connection?.close()
            connection = null
        }
    }
}
