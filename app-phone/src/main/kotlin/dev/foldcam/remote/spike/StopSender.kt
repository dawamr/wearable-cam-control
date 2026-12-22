package dev.foldcam.remote.spike

/**
 * Menghentikan thread pengirim sink. Saat socket putus, pengirim melepas sinknya sendiri; meng-interrupt
 * diri sendiri di situ membuat join() berikutnya melempar InterruptedException.
 */
fun stopSender(sender: Thread) {
    if (sender !== Thread.currentThread()) sender.interrupt()
}
