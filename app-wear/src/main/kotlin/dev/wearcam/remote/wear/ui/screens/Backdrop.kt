package dev.wearcam.remote.wear.ui.screens

import androidx.compose.ui.graphics.Color

private const val DIM = 0.72f

/**
 * Lapisan di atas frame terakhir. Selagi kamera di depan, frame itu hanya diredupkan. Sesudah HP
 * meninggalkan kamera ditutup penuh: frame terakhir bisa berisi layar recent apps.
 */
internal fun lastFrameBackdrop(cameraOpen: Boolean): Color = Color.Black.copy(alpha = if (cameraOpen) DIM else 1f)
