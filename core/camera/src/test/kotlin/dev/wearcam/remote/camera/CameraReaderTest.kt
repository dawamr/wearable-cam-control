package dev.wearcam.remote.camera

import dev.wearcam.remote.protocol.CameraMode
import dev.wearcam.remote.protocol.ControlMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private val THREE_MODES = listOf(CameraMode.PHOTO, CameraMode.VIDEO, CameraMode.PORTRAIT)

/**
 * Dump uiautomator dari Meizu. Dump penuh memuat view "tidak penting"; layanan aksesibilitas baru
 * melihat isi yang sama dengan flagIncludeNotImportantViews.
 */
private fun dump(name: String): List<ScreenNode> {
    val file = File("../../docs/superpowers/specs/flyme-dumps/$name.xml")
    val elements =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(file)
            .getElementsByTagName("node")
    return (0 until elements.length).map { index ->
        val node = elements.item(index) as Element
        val edges = Regex("""\d+""").findAll(node.getAttribute("bounds")).map { it.value.toInt() }.iterator()
        ScreenNode(
            node.getAttribute("resource-id").substringAfter(":id/").ifEmpty { null },
            node.getAttribute("text").ifEmpty { null },
            Bounds(edges.next(), edges.next(), edges.next(), edges.next()),
        )
    }
}

private fun node(
    id: String,
    text: String? = null,
    width: Int = 200,
) = ScreenNode(id, text, Bounds(0, 0, width, 100))

class CameraReaderTest {
    private val flyme = requireNotNull(profileFor("com.flyme.bxcamera"))
    private val controls = requireNotNull(flyme.controls)

    private fun read(nodes: List<ScreenNode>) = readCamera(flyme, nodes)

    private fun photo(
        mode: CameraMode,
        lenses: List<String>,
        lens: String?,
        recording: Int? = null,
    ) = ControlMessage.Camera(true, mode, THREE_MODES, lenses, lens, recording)

    @Test
    fun photoShowsThreeLensesWithOneSelected() {
        assertEquals(photo(CameraMode.PHOTO, listOf("0.5", "1", "2"), "1"), read(dump("photo")))
    }

    @Test
    fun aLoneChipIsTheOnlyLens() {
        assertEquals(photo(CameraMode.PHOTO, listOf("1"), "1"), read(dump("photo-one-chip")))
    }

    @Test
    fun draggedZoomIsReported() {
        assertEquals(photo(CameraMode.PHOTO, listOf("1.6"), "1.6"), read(dump("photo-zoom-dragged")))
    }

    @Test
    fun portraitHasNoUltraWide() {
        assertEquals(photo(CameraMode.PORTRAIT, listOf("1", "2"), "1"), read(dump("portrait")))
    }

    @Test
    fun idleVideoIsNotRecording() {
        val camera = read(dump("video"))

        assertEquals(CameraMode.VIDEO, camera.mode)
        assertNull(camera.recordingSeconds)
    }

    @Test
    fun recordingReportsTheCameraClock() {
        assertEquals(photo(CameraMode.VIDEO, listOf("0.5", "1", "2"), "1", 6), read(dump("recording")))
    }

    @Test
    fun unknownRootIsOther() {
        assertEquals(CameraMode.OTHER, read(listOf(node("camera_panorama_root"), node("shutter_button"))).mode)
        assertEquals(CameraMode.OTHER, read(listOf(node("camera_time_lapse_root"))).mode)
    }

    @Test
    fun aScreenWithoutModeOrShutterProvesNothing() {
        // Dialog kamera (memori penuh, panas) atau layar peralihan: jam harus mempertahankan REC terakhir.
        val dialog = listOf(node("bx_zoom_first", "1x"), node("recording_time", "00:00:05"))

        assertEquals(ControlMessage.Camera(open = false), read(dialog))
        assertEquals(ControlMessage.Camera(open = false), read(emptyList()))
    }

    @Test
    fun aRunningClockMeansRecordingEvenWithTheRecordingButtonsHidden() {
        fun recording(clock: String) = read(listOf(node("camera_video_root"), node("recording_time", clock))).recordingSeconds

        assertEquals(12, recording("00:00:12"))
        assertNull(recording("00:00:00"))
    }

    @Test
    fun chipsWithEmptyTextAreDropped() {
        val chips = listOf(node("bx_zoom_first", ""), node("bx_zoom_second", "1x"), node("bx_zoom_third"))
        val camera = read(chips + node("camera_photo_root"))

        assertEquals(listOf("1"), camera.lenses)
        assertEquals("1", camera.lens)
    }

    @Test
    fun recordingClockOverAnHourOrUnreadable() {
        fun clock(text: String) =
            read(listOf(node("camera_video_root"), node("riv_video_pause"), node("recording_time", text))).recordingSeconds

        assertEquals(3723, clock("01:02:03"))
        assertEquals(0, clock("--"))
        assertEquals(0, clock("00:00:xx"))
    }

    @Test
    fun aProfileWithoutControlsIsPlainPhoto() {
        assertEquals(ControlMessage.Camera(open = true), readCamera(profileFor("com.oplus.camera"), dump("recording")))
    }

    @Test
    fun noProfileIsClosed() {
        assertEquals(ControlMessage.Camera(open = false), readCamera(null, dump("photo")))
    }

    @Test
    fun modeTitleOnScreenIsPressedDirectly() {
        assertEquals("VIDEO", nextModeTitle(controls, dump("photo"), CameraMode.PHOTO, CameraMode.VIDEO)?.text)
    }

    @Test
    fun anOffScreenTitleIsReachedThroughAVisibleOne() {
        val nodes = listOf(node("bx_module_title", "PHOTO"), node("bx_module_title", "PORTRAIT", width = 9))

        assertEquals("PHOTO", nextModeTitle(controls, nodes, CameraMode.OTHER, CameraMode.PORTRAIT)?.text)
    }

    @Test
    fun noVisibleTitleGivesNull() {
        assertNull(nextModeTitle(controls, listOf(node("camera_video_root")), CameraMode.VIDEO, CameraMode.PHOTO))
    }

    @Test
    fun onlyALoneChipCanBeTheReveal() {
        val revealing = controls.copy(revealByChip = true)

        assertNull(collapsedChip(revealing, dump("photo")))
        assertEquals("1x", collapsedChip(revealing, dump("photo-one-chip"))?.text)
        assertNull(collapsedChip(controls.copy(revealByChip = false), dump("photo-one-chip")))
    }

    @Test
    fun lensChipIsFoundByItsNumber() {
        val chip = requireNotNull(lensChip(controls, dump("photo"), "0.5"))

        assertEquals(529 to 2100, chip.bounds.centerX to chip.bounds.centerY)
        assertNull(lensChip(controls, dump("portrait"), "0.5"))
    }
}
