package dev.wearcam.remote.camera

import dev.wearcam.remote.protocol.CameraMode
import dev.wearcam.remote.protocol.ControlMessage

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
    val controls = profile?.controls ?: return ControlMessage.Camera(open = profile != null)
    val root = nodes.firstNotNullOfOrNull { controls.modeRoots[it.id] }
    // Tanpa akar mode maupun shutter (dialog kamera, layar peralihan) tidak ada yang terbukti, termasuk
    // "tidak merekam": dilaporkan tidak terbaca supaya jam mempertahankan keadaan terakhir.
    val readable = root != null || nodes.any { it.id in profile.shutterIds }
    return if (readable) controls.seen(root ?: CameraMode.OTHER, nodes) else ControlMessage.Camera(open = false)
}

private fun CameraControls.seen(
    mode: CameraMode,
    nodes: List<ScreenNode>,
): ControlMessage.Camera {
    val chips = lensChips(this, nodes)
    return ControlMessage.Camera(
        open = true,
        mode = mode,
        // Deretan mode hilang selagi merekam, jadi daftarnya tidak dibaca dari layar.
        modes = SELECTABLE,
        lenses = chips.map { it.lens },
        lens = chips.firstOrNull { it.selected }?.lens,
        recordingSeconds = if (mode == CameraMode.VIDEO) recordingSeconds(this, nodes) else null,
    )
}

/** Tombol rekam bisa tersembunyi (zoom digeser), jadi jam yang berjalan juga berarti merekam. */
private fun recordingSeconds(
    controls: CameraControls,
    nodes: List<ScreenNode>,
): Int? {
    val clock = seconds(nodes.firstOrNull { it.id == controls.recordingTimeId }?.text)
    return clock.takeIf { it > 0 || nodes.any { node -> node.id in controls.recordingIds } }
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

/** Chip yang tersisa dari panel yang menyusut, bila profilnya bisa membukanya dengan mengetuknya. */
fun collapsedChip(
    controls: CameraControls,
    nodes: List<ScreenNode>,
): ScreenNode? = if (controls.revealByChip) lensChips(controls, nodes).singleOrNull()?.node else null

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
