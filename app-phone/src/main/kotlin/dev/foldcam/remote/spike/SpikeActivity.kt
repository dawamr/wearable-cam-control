package dev.foldcam.remote.spike

import android.Manifest
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.net.Inet4Address
import java.net.NetworkInterface

class SpikeActivity : ComponentActivity() {
    private val consent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                ScreenCaptureService.start(this, result.resultCode, data)
            }
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.padding(32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val running = ScreenCaptureService.running.value
                        Text(if (running) "Sesi berjalan" else "Sesi mati")
                        Text("Alamat HP: ${wifiAddress() ?: "Wi-Fi tidak tersambung"}")
                        Button(onClick = ::askForConsent, enabled = !running) { Text("Mulai sesi") }
                        Button(onClick = { ScreenCaptureService.stop(this@SpikeActivity) }, enabled = running) {
                            Text("Akhiri sesi")
                        }
                    }
                }
            }
        }
    }

    private fun wifiAddress(): String? =
        NetworkInterface
            .getNetworkInterfaces()
            .asSequence()
            .filter { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.asSequence() }
            .firstOrNull { it is Inet4Address }
            ?.hostAddress

    private fun askForConsent() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        // API 34+: hanya "seluruh layar", karena mode satu aplikasi menyembunyikan preview kamera di ColorOS.
        val intent =
            if (Build.VERSION.SDK_INT >= 34) {
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                manager.createScreenCaptureIntent()
            }
        consent.launch(intent)
    }
}
