package dev.foldcam.remote

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.foldcam.remote.session.CalibrationStore
import javax.inject.Inject

@HiltAndroidApp
class FoldCamApp : Application() {
    /** Dibuat bersama proses: titik kalibrasi harus sudah terpasang sebelum tekanan pertama. */
    @Inject
    lateinit var calibration: CalibrationStore
}
