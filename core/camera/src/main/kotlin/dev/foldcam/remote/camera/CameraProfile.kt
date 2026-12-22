package dev.foldcam.remote.camera

/** Hal yang khas satu merek kamera. Daftar paketnya harus sama dengan res/xml/shutter_service.xml. */
data class CameraProfile(
    val packages: Set<String>,
    /** Tombolnya hanya andal bila disentuh, bukan lewat ACTION_CLICK. */
    val touchOnly: Boolean,
    val shutterIds: Set<String>,
    val shutterLabels: Set<String>,
    /** Koordinat cadangan shutter, ternormalisasi terhadap jendela kamera. */
    val fallbackX: Float = 0.5f,
    val fallbackY: Float = 0.9f,
) {
    fun isShutter(
        viewId: String?,
        text: CharSequence?,
        description: CharSequence?,
    ): Boolean =
        viewId?.substringAfterLast('/') in shutterIds ||
            listOf(text, description).any { it?.toString()?.trim()?.lowercase() in shutterLabels }
}

private val SHUTTER_IDS = setOf("shutter_button", "shutter")
private val SHUTTER_LABELS = setOf("shutter", "capture", "take photo", "ambil foto", "jepret", "rana")

val cameraProfiles: List<CameraProfile> =
    listOf(
        CameraProfile(setOf("com.oplus.camera", "com.oppo.camera"), touchOnly = false, SHUTTER_IDS, SHUTTER_LABELS),
        CameraProfile(setOf("com.flyme.bxcamera"), touchOnly = true, SHUTTER_IDS, SHUTTER_LABELS),
    )

fun profileFor(packageName: CharSequence?): CameraProfile? = cameraProfiles.firstOrNull { packageName?.toString() in it.packages }
