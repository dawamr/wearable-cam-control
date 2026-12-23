package dev.wearcam.remote.design

private const val SETTLE_MS = 500L

/** Tombol yang baru muncul menggantikan tombol lain mengabaikan tap kedua dari tap ganda. */
fun acceptsTap(
    revealedAtMs: Long,
    nowMs: Long,
): Boolean = nowMs - revealedAtMs >= SETTLE_MS

/**
 * Kapan tombol terakhir berganti rupa. Hanya kemunculan pertama di layar yang boleh tidak dijaga, jadi
 * kembali ke rupa semula (rekam lalu stop) tetap dijaga. Panggil [next] sekali tiap berganti.
 */
class Reveals(
    private val guardFirst: Boolean,
) {
    private var shown = false

    fun next(nowMs: Long): Long {
        val free = !shown && !guardFirst
        shown = true
        return if (free) 0L else nowMs
    }
}
