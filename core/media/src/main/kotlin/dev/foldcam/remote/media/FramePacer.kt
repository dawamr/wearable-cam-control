package dev.foldcam.remote.media

/** Membatasi laju frame mentah sebelum masuk encoder. */
class FramePacer(
    targetFps: Int,
) {
    private val intervalNs = 1_000_000_000L / targetFps
    private var nextDueNs: Long? = null

    fun shouldRender(timestampNs: Long): Boolean {
        val due = nextDueNs
        if (due != null && timestampNs < due - TOLERANCE_NS) return false
        val next = (due ?: timestampNs) + intervalNs
        nextDueNs = if (next < timestampNs) timestampNs + intervalNs else next
        return true
    }

    private companion object {
        const val TOLERANCE_NS = 2_000_000L
    }
}
