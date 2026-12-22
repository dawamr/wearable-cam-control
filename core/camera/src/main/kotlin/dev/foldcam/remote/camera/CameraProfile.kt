package dev.foldcam.remote.camera

import dev.foldcam.remote.protocol.CameraMode

/** Tempat mode, zoom, dan rekaman di layar kamera; semua id tanpa "paket:id/". */
data class CameraControls(
    val modeRoots: Map<String, CameraMode>,
    val modeTitleId: String,
    /** Teks judul mode, huruf kecil. */
    val modeLabels: Map<CameraMode, Set<String>>,
    val lensIds: List<String>,
    /** Panel zoom yang menyusut bisa dibuka dengan mengetuk satu-satunya chip yang tersisa. */
    val revealByChip: Boolean,
    /** Salah satunya terlihat hanya selagi merekam. */
    val recordingIds: Set<String>,
    val recordingTimeId: String,
)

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
    /** null: hanya shutter yang dikenal. */
    val controls: CameraControls? = null,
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

private val FLYME_CONTROLS =
    CameraControls(
        modeRoots =
            mapOf(
                "camera_photo_root" to CameraMode.PHOTO,
                "camera_video_root" to CameraMode.VIDEO,
                "camera_portrait_root" to CameraMode.PORTRAIT,
                "camera_time_lapse_root" to CameraMode.OTHER,
            ),
        modeTitleId = "bx_module_title",
        modeLabels =
            mapOf(
                CameraMode.PHOTO to setOf("photo", "foto"),
                CameraMode.VIDEO to setOf("video"),
                CameraMode.PORTRAIT to setOf("portrait", "potret"),
            ),
        lensIds = listOf("bx_zoom_first", "bx_zoom_second", "bx_zoom_third"),
        // Belum terbukti di perangkat (docs/stage34-results.md, "Zoom chips").
        revealByChip = false,
        recordingIds = setOf("riv_video_pause", "riv_video_snap"),
        recordingTimeId = "recording_time",
    )

val cameraProfiles: List<CameraProfile> =
    listOf(
        CameraProfile(setOf("com.oplus.camera", "com.oppo.camera"), touchOnly = false, SHUTTER_IDS, SHUTTER_LABELS),
        CameraProfile(setOf("com.flyme.bxcamera"), touchOnly = true, SHUTTER_IDS, SHUTTER_LABELS, controls = FLYME_CONTROLS),
    )

fun profileFor(packageName: CharSequence?): CameraProfile? = cameraProfiles.firstOrNull { packageName?.toString() in it.packages }
