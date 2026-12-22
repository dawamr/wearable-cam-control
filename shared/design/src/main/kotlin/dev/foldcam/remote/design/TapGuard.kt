package dev.foldcam.remote.design

private const val SETTLE_MS = 500L

/** Tombol yang baru muncul menggantikan tombol lain mengabaikan tap kedua dari tap ganda. */
fun acceptsTap(
    revealedAtMs: Long,
    nowMs: Long,
): Boolean = nowMs - revealedAtMs >= SETTLE_MS
