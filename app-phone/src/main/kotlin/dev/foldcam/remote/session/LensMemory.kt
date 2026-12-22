package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
import java.util.concurrent.ConcurrentHashMap

/**
 * Daftar lensa lengkap terakhir tiap mode. Panel zoom Flyme menyusut jadi satu chip saat didiamkan, padahal
 * lensa lain masih ada. Aman dipakai dari beberapa thread.
 */
class LensMemory {
    private val full = ConcurrentHashMap<CameraMode, List<String>>()

    fun fill(seen: ControlMessage.Camera): ControlMessage.Camera =
        when {
            !seen.open -> seen
            seen.lenses.size > 1 -> seen.also { full[it.mode] = it.lenses }
            seen.lenses.size == 1 -> full[seen.mode]?.let { seen.copy(lenses = it) } ?: seen
            else -> seen
        }

    fun forget(mode: CameraMode) {
        full.remove(mode)
    }
}
