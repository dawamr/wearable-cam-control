package dev.foldcam.remote.camera

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CameraProfileTest {
    private val oppo = requireNotNull(profileFor("com.oplus.camera"))

    @Test
    fun unknownForegroundAppHasNoProfile() {
        assertNull(profileFor("com.whatsapp"))
        assertNull(profileFor("com.oplus.camera.evil"))
        assertNull(profileFor(null))
    }

    @Test
    fun flymeIsTouchOnlyOppoClicks() {
        assertTrue(requireNotNull(profileFor("com.flyme.bxcamera")).touchOnly)
        assertFalse(oppo.touchOnly)
        assertFalse(requireNotNull(profileFor("com.oppo.camera")).touchOnly)
    }

    @Test
    fun packageListMatchesTheServiceXml() {
        val xml = File("src/main/res/xml/shutter_service.xml").readText()
        val attribute = Regex("""android:packageNames="([^"]+)"""")
        val listed = attribute.find(xml)!!.groupValues[1].split(",")

        assertEquals(cameraProfiles.flatMap { it.packages }.toSet(), listed.toSet())
    }

    @Test
    fun theServiceAsksForViewsTheSystemThinksUnimportant() {
        // Akar mode Flyme (camera_video_root) wadah "tidak penting": tanpa flag ini tiap mode terbaca Lain.
        val xml = File("src/main/res/xml/shutter_service.xml").readText()
        val flags = Regex("""android:accessibilityFlags="([^"]+)"""").find(xml)!!.groupValues[1].split("|")

        assertTrue("flagReportViewIds" in flags)
        assertTrue("flagIncludeNotImportantViews" in flags)
        // Untuk tahu apakah ada jendela lain di atas titik yang mau disentuh.
        assertTrue("flagRetrieveInteractiveWindows" in flags)
    }

    @Test
    fun recognisesShutterNodes() {
        assertTrue(oppo.isShutter("com.oplus.camera:id/shutter_button", null, null))
        assertTrue(oppo.isShutter(null, null, "Shutter"))
        assertTrue(oppo.isShutter(null, null, "Ambil foto"))
        assertTrue(oppo.isShutter(null, "Take photo", null))
    }

    @Test
    fun ignoresOtherControls() {
        assertFalse(oppo.isShutter(null, null, "Switch camera"))
        assertFalse(oppo.isShutter(null, null, "Gallery"))
        assertFalse(oppo.isShutter("com.oplus.camera:id/shutter_speed", null, "Shutter speed"))
        assertFalse(oppo.isShutter(null, null, null))
    }

    @Test
    fun pressingWithoutTheAccessibilityServiceSaysSo() {
        assertFalse(CameraController.available)
        assertEquals("accessibility_off", runBlocking { CameraController.pressShutter() })
    }

    @Test
    fun readingWithoutTheServiceSaysTheServiceIsOff() {
        assertEquals(ControlMessage.Camera(open = false, serviceOff = true), runBlocking { CameraController.read() })
    }

    @Test
    fun pressingModeOrLensWithoutTheServiceSaysSo() {
        assertEquals("accessibility_off", runBlocking { CameraController.pressMode(CameraMode.VIDEO) })
        assertEquals("accessibility_off", runBlocking { CameraController.pressLens("0.5") })
    }
}
