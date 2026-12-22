package dev.foldcam.remote.spike

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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

    private val permissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wanted = mutableListOf(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(wanted.toTypedArray())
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
                        // Sementara: membuktikan apakah pengecualian baterai bawaan cukup di Meizu.
                        Button(onClick = ::askBatteryExemption) { Text("Izinkan berjalan di latar") }
                        Button(onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                            Text("Buka setelan Accessibility")
                        }
                        Button(onClick = { ScreenCaptureService.stop(this@SpikeActivity) }, enabled = running) {
                            Text("Akhiri sesi")
                        }
                    }
                }
            }
        }
    }

    @android.annotation.SuppressLint("BatteryLife")
    private fun askBatteryExemption() {
        val uri = android.net.Uri.parse("package:$packageName")
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri))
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
