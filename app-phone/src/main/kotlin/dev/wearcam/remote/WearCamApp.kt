package dev.wearcam.remote

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.wearcam.remote.session.CalibrationStore
import javax.inject.Inject

@HiltAndroidApp
class WearCamApp : Application() {
    /** Dibuat bersama proses: titik kalibrasi harus sudah terpasang sebelum tekanan pertama. */
    @Inject
    lateinit var calibration: CalibrationStore
}
