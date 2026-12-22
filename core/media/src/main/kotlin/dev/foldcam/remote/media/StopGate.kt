package dev.foldcam.remote.media

/**
 * Memisahkan callback codec dari penghentiannya, yang berjalan di thread lain: codec yang sedang atau sudah
 * dihentikan melempar dari buffernya, dan itu mematikan seluruh aplikasi.
 */
class StopGate {
    private val lock = Any()
    private var stopped = false

    /** Menjalankan [work] hanya selagi belum dihentikan. */
    fun whileRunning(work: () -> Unit) {
        synchronized(lock) { if (!stopped) work() }
    }

    /** Menunggu pekerjaan yang sedang jalan selesai, lalu menjalankan [stopping]. */
    fun stop(stopping: () -> Unit) {
        synchronized(lock) {
            stopped = true
            stopping()
        }
    }
}
