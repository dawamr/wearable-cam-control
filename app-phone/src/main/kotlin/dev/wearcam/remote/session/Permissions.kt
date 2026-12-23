package dev.wearcam.remote.session

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import dev.wearcam.remote.ui.state.Step

private const val PREFS = "onboarding"
private const val CAPTURE_EXPLAINED = "captureExplained"
private const val BACKGROUND_SKIPPED = "backgroundSkipped"

/** Buat di onCreate: peluncur izin harus terdaftar sebelum Activity dimulai. */
class Permissions(
    private val activity: ComponentActivity,
    private val changed: () -> Unit,
) {
    private val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var asked: String? = null
    private val request =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // Ditolak permanen: dialog tidak muncul lagi, jadi buka Setelan.
            val permission = asked
            if (!granted && permission != null && !activity.shouldShowRequestPermissionRationale(permission)) {
                openAppDetails()
            }
            changed()
        }

    fun granted(): Set<Step> = Step.entries.filterTo(mutableSetOf(), ::has)

    fun skipped(): Set<Step> = if (prefs.getBoolean(BACKGROUND_SKIPPED, false)) setOf(Step.BACKGROUND) else emptySet()

    /** Hanya izin latar yang bisa dilewati. */
    fun skip(step: Step) {
        if (!step.skippable) return
        prefs.edit { putBoolean(BACKGROUND_SKIPPED, true) }
        changed()
    }

    fun grant(step: Step) {
        when (step) {
            // Persetujuan rekam layar diminta tiap "Mulai sesi"; langkah ini hanya penjelasan.
            Step.SCREEN_CAPTURE -> {
                prefs.edit { putBoolean(CAPTURE_EXPLAINED, true) }
                changed()
            }
            Step.ACCESSIBILITY -> activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Step.NOTIFICATIONS -> grantNotifications()
            Step.BLUETOOTH -> ask(Manifest.permission.BLUETOOTH_CONNECT)
            Step.BACKGROUND -> askBatteryExemption()
        }
    }

    private fun has(step: Step): Boolean =
        when (step) {
            Step.SCREEN_CAPTURE -> prefs.getBoolean(CAPTURE_EXPLAINED, false)
            Step.ACCESSIBILITY ->
                activity
                    .getSystemService(AccessibilityManager::class.java)
                    .getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .any { it.resolveInfo.serviceInfo.packageName == activity.packageName }
            Step.NOTIFICATIONS -> activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
            Step.BLUETOOTH ->
                activity.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            Step.BACKGROUND ->
                activity.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(activity.packageName)
        }

    private fun grantNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ask(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            activity.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName),
            )
        }
    }

    private fun ask(permission: String) {
        asked = permission
        request.launch(permission)
    }

    @SuppressLint("BatteryLife")
    private fun askBatteryExemption() {
        activity.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri()))
    }

    private fun openAppDetails() {
        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()))
    }

    private fun packageUri() = Uri.parse("package:${activity.packageName}")
}
