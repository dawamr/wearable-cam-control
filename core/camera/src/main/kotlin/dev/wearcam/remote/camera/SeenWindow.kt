package dev.wearcam.remote.camera

/** Satu jendela di layar. [owner] dipanggil hanya untuk jendela yang memegang fokus. */
internal class SeenWindow(
    val focused: Boolean,
    val owner: () -> CharSequence?,
)

/**
 * Jendela yang memegang fokus input milik kamera yang dikenal. "Jendela aktif" tidak cukup: selagi
 * menuju recent apps ia masih kamera, sedangkan fokus sudah lepas sejak gerakan dimulai.
 */
internal fun cameraHasFocus(windows: List<SeenWindow>): Boolean = profileFor(windows.firstOrNull { it.focused }?.owner?.invoke()) != null
