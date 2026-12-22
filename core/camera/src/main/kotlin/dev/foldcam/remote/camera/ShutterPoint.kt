package dev.foldcam.remote.camera

/** Titik shutter hasil kalibrasi, ternormalisasi terhadap jendela kamera berukuran tertentu. */
data class ShutterPoint(
    val x: Float,
    val y: Float,
    val windowWidth: Int,
    val windowHeight: Int,
) {
    /** Koordinat layar, atau null bila ukuran jendela kamera lain (misalnya layar dalam vs luar). */
    fun on(window: Bounds): Pair<Float, Float>? =
        if (window.width == windowWidth && window.height == windowHeight) {
            window.left + x * windowWidth to window.top + y * windowHeight
        } else {
            null
        }
}
