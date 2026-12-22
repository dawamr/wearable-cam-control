package dev.foldcam.remote.media

/**
 * Menghentikan thread pengirim sink. Saat socket putus, pengirim melepas sinknya sendiri; meng-interrupt
 * diri sendiri di situ membuat join() berikutnya melempar InterruptedException.
 */
fun stopSender(sender: Thread) {
    if (sender !== Thread.currentThread()) sender.interrupt()
}

/** Menunggu [worker] selesai tanpa melempar, lalu mengembalikan status interrupt pemanggil. */
fun joinThroughInterrupt(worker: Thread) {
    val interrupted = Thread.interrupted()
    worker.join()
    if (interrupted) Thread.currentThread().interrupt()
}
