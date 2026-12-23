package dev.foldcam.remote.session

/**
 * Keran antara layar HP dan encoder. Tertutup sampai kamera terbukti di depan, jadi layar aplikasi lain
 * tidak pernah keluar dari HP.
 */
internal class FrameGate<S : Any>(
    private val show: (S?) -> Unit,
) {
    private var surface: S? = null
    private var open = false

    @Synchronized
    fun attach(next: S?) {
        surface = next
        show(next.takeIf { open })
    }

    @Synchronized
    fun allow(allowed: Boolean) {
        if (allowed == open) return
        open = allowed
        show(surface.takeIf { allowed })
    }
}
