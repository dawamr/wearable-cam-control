package dev.foldcam.remote.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Penjaga cakupan aksesibilitas: melebarkannya harus disengaja, bukan ikut terbawa. */
class ServiceScopeTest {
    private val service =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(File("src/main/res/xml/shutter_service.xml"))
            .documentElement

    @Test
    fun theServiceIsLimitedToTheKnownCameraApps() {
        val declared = service.getAttribute("android:packageNames").split(',').toSet()

        assertEquals(cameraProfiles.flatMap { it.packages }.toSet(), declared)
    }

    // Menyatakan diri alat bantu disabilitas padahal bukan dianggap menipu oleh Play Protect.
    @Test
    fun theServiceDoesNotClaimToBeAnAccessibilityTool() {
        assertFalse(service.hasAttribute("android:isAccessibilityTool"))
    }
}
