package dev.wearcam.remote.media

/** Menghitung frame yang benar-benar dirender. */
class FpsMeter {
    private val recent = ArrayDeque<Long>()
    private var first = 0L
    private var count = 0

    @Synchronized
    fun onFrame(nowMs: Long) {
        if (count == 0) first = nowMs
        count++
        recent.addLast(nowMs)
        trim(nowMs)
    }

    @Synchronized
    fun currentFps(nowMs: Long): Int {
        trim(nowMs)
        return recent.size
    }

    /** Rata-rata sejak frame pertama; jeda tanpa frame menurunkan angkanya. */
    @Synchronized
    fun averageFps(nowMs: Long): Double = if (count < 2 || nowMs <= first) 0.0 else (count - 1) * MS_PER_SECOND.toDouble() / (nowMs - first)

    private fun trim(nowMs: Long) {
        while (recent.isNotEmpty() && recent.first() <= nowMs - MS_PER_SECOND) recent.removeFirst()
    }

    private companion object {
        const val MS_PER_SECOND = 1_000L
    }
}
