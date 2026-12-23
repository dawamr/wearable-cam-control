package dev.wearcam.remote.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.widget.Toast
import dev.wearcam.remote.R
import dev.wearcam.remote.camera.cameraProfiles

/**
 * Kamera yang dikenal WearCam dicoba lebih dulu dengan nama paketnya; null berarti biarkan sistem yang
 * memilih. Tanpa ini, HP dengan dua aplikasi kamera menampilkan pemilih, dan kamera lain tidak bisa
 * dikendalikan dari jam.
 */
internal fun startFirstCamera(start: (String?) -> Boolean): Boolean = (cameraProfiles.flatMap { it.packages } + null).any(start)

/** Membuka aplikasi kamera bawaan; false (dengan pemberitahuan) bila tidak ada. */
internal fun Context.openCameraApp(): Boolean {
    val opened =
        startFirstCamera { target ->
            val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(intent.setPackage(target))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    if (!opened) Toast.makeText(this, R.string.no_camera_app, Toast.LENGTH_LONG).show()
    return opened
}
