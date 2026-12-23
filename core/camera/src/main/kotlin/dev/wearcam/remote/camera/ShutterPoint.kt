package dev.wearcam.remote.camera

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

/** Titik dari satu ketukan di layar; null bila di luar jendela kamera. */
fun shutterPointAt(
    rawX: Float,
    rawY: Float,
    window: Bounds,
): ShutterPoint? {
    if (window.width <= 0 || window.height <= 0) return null
    val x = (rawX - window.left) / window.width
    val y = (rawY - window.top) / window.height
    return if (x in 0f..1f && y in 0f..1f) ShutterPoint(x, y, window.width, window.height) else null
}
