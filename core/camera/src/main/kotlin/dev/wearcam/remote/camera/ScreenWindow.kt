package dev.wearcam.remote.camera

/** Satu jendela di layar; [layer] lebih besar berarti lebih di atas. Hanya letaknya, bukan isinya. */
data class ScreenWindow(
    val id: Int,
    val layer: Int,
    val bounds: Bounds,
)

/**
 * True bila sentuhan di titik itu sampai ke jendela [target]. Jendela kecil, gelembung, atau banner di atas
 * kamera akan menerima sentuhannya, jadi tekanan harus ditolak.
 */
fun reaches(
    x: Float,
    y: Float,
    target: Int,
    windows: List<ScreenWindow>,
): Boolean {
    val top =
        windows
            .filter { x >= it.bounds.left && x < it.bounds.right && y >= it.bounds.top && y < it.bounds.bottom }
            .maxByOrNull { it.layer }
    return top == null || top.id == target
}
