package dev.foldcam.remote.camera

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage

/** Judul mode yang lebih sempit dari ini sedang tergeser keluar layar. */
private const val MIN_TITLE_PX = 96
private const val SECONDS_PER_MINUTE = 60
private val SELECTABLE = listOf(CameraMode.PHOTO, CameraMode.VIDEO, CameraMode.PORTRAIT)
private val CLOCK = Regex("""(\d+):(\d\d):(\d\d)""")

data class Bounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
}

/** Satu node layar kamera yang terlihat; [id] tanpa "paket:id/". */
data class ScreenNode(
    val id: String?,
    val text: String?,
    val bounds: Bounds,
)

/** Keadaan kamera dari isi layarnya; [profile] null berarti kamera yang dikenal tidak di depan. */
fun readCamera(
    profile: CameraProfile?,
    nodes: List<ScreenNode>,
): ControlMessage.Camera {
    if (profile == null) return ControlMessage.Camera(open = false)
    val controls = profile.controls ?: return ControlMessage.Camera(open = true)
    val mode = nodes.firstNotNullOfOrNull { controls.modeRoots[it.id] } ?: CameraMode.OTHER
    val chips = lensChips(controls, nodes)
    val recording = mode == CameraMode.VIDEO && nodes.any { it.id in controls.recordingIds }
    return ControlMessage.Camera(
        open = true,
        mode = mode,
        // Deretan mode hilang selagi merekam, jadi daftarnya tidak dibaca dari layar.
        modes = SELECTABLE,
        lenses = chips.map { it.lens },
        lens = chips.firstOrNull { it.selected }?.lens,
        recordingSeconds = if (recording) seconds(nodes.firstOrNull { it.id == controls.recordingTimeId }?.text) else null,
    )
}

/** Judul mode yang ditekan untuk menuju [target]; bila ia tergeser keluar, judul lain dulu. */
fun nextModeTitle(
    controls: CameraControls,
    nodes: List<ScreenNode>,
    current: CameraMode,
    target: CameraMode,
): ScreenNode? {
    val titles = nodes.filter { it.id == controls.modeTitleId && it.bounds.width >= MIN_TITLE_PX }

    fun title(mode: CameraMode) =
        titles.firstOrNull {
            it.text?.trim()?.lowercase() in
                controls.modeLabels[mode].orEmpty()
        }
    return title(target) ?: SELECTABLE.filter { it != current }.firstNotNullOfOrNull(::title)
}

fun lensChip(
    controls: CameraControls,
    nodes: List<ScreenNode>,
    lens: String,
): ScreenNode? = lensChips(controls, nodes).firstOrNull { it.lens == lens }?.node

private class Chip(
    val node: ScreenNode,
    val lens: String,
    val selected: Boolean,
)

private fun lensChips(
    controls: CameraControls,
    nodes: List<ScreenNode>,
): List<Chip> =
    controls.lensIds.mapNotNull { id ->
        val node = nodes.firstOrNull { it.id == id }
        val text = node?.text?.trim().orEmpty()
        val lens = text.removeSuffix("x")
        if (node == null || lens.isEmpty()) null else Chip(node, lens, selected = lens != text)
    }

private fun seconds(clock: String?): Int {
    val parts = CLOCK.matchEntire(clock?.trim().orEmpty())?.groupValues?.drop(1) ?: return 0
    return parts.fold(0) { total, part -> total * SECONDS_PER_MINUTE + part.toInt() }
}
