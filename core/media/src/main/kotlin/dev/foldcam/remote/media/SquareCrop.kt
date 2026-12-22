@file:Suppress("ktlint:standard:filename", "MatchingDeclarationName")

package dev.foldcam.remote.media

import kotlin.math.min
import kotlin.math.roundToInt

data class CropRect(
    val left: Int,
    val top: Int,
    val side: Int,
)

/** Persegi di dalam layar; [centerX]/[centerY] ternormalisasi 0..1, [fraction] relatif ke sisi pendek. */
fun squareCrop(
    width: Int,
    height: Int,
    centerX: Float = 0.5f,
    centerY: Float = 0.5f,
    fraction: Float = 1f,
): CropRect {
    val side = (min(width, height) * fraction).roundToInt().coerceIn(1, min(width, height))
    val left = (width * centerX - side / 2f).roundToInt().coerceIn(0, width - side)
    val top = (height * centerY - side / 2f).roundToInt().coerceIn(0, height - side)
    return CropRect(left, top, side)
}
