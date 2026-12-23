package dev.wearcam.remote.ui

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

internal fun Context.bluetoothOn() = getSystemService(BluetoothManager::class.java).adapter.isEnabled

/** Mengabarkan Bluetooth menyala atau mati antara [start] dan [stop]. */
internal class BluetoothFollower(
    private val context: Context,
    private val changed: (on: Boolean) -> Unit,
) {
    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                    BluetoothAdapter.STATE_ON -> changed(true)
                    BluetoothAdapter.STATE_TURNING_OFF -> changed(false)
                }
            }
        }

    /** Juga mengabarkan keadaan sekarang: bisa sudah berubah selagi tidak diikuti. */
    fun start() {
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            // Pengirimnya aplikasi Bluetooth, bukan sistem: tanpa EXPORTED kabarnya tidak pernah sampai.
            // Aksi ini hanya bisa dikirim Android sendiri, jadi aplikasi lain tidak bisa memalsukannya.
            ContextCompat.RECEIVER_EXPORTED,
        )
        changed(context.bluetoothOn())
    }

    fun stop() = context.unregisterReceiver(receiver)
}
