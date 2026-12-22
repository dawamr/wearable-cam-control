package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.CameraMode.PHOTO
import dev.foldcam.remote.protocol.CameraMode.PORTRAIT
import dev.foldcam.remote.protocol.ControlMessage.Camera
import org.junit.Assert.assertEquals
import org.junit.Test

private fun seen(
    mode: CameraMode,
    lens: String?,
    vararg lenses: String,
) = Camera(open = true, mode = mode, lenses = lenses.toList(), lens = lens)

class LensMemoryTest {
    private val memory = LensMemory()

    @Test
    fun aCollapsedPanelKeepsTheLastFullList() {
        memory.fill(seen(PHOTO, "1", "0.5", "1", "2"))

        assertEquals(seen(PHOTO, "1", "0.5", "1", "2"), memory.fill(seen(PHOTO, "1", "1")))
    }

    @Test
    fun eachModeHasItsOwnList() {
        memory.fill(seen(PHOTO, "1", "0.5", "1", "2"))

        assertEquals(seen(PORTRAIT, "1", "1"), memory.fill(seen(PORTRAIT, "1", "1")))
    }

    @Test
    fun aDraggedZoomStaysSelected() {
        memory.fill(seen(PHOTO, "1", "0.5", "1", "2"))

        assertEquals("1.6", memory.fill(seen(PHOTO, "1.6", "1.6")).lens)
    }

    @Test
    fun aForgottenListIsNotOffered() {
        memory.fill(seen(PHOTO, "1", "0.5", "1", "2"))
        memory.forget(PHOTO)

        assertEquals(listOf("1"), memory.fill(seen(PHOTO, "1", "1")).lenses)
    }

    // Layar yang tidak menampilkan chip sama sekali, atau kamera yang tertutup, bukan panel yang menyusut.
    @Test
    fun noChipsOrAClosedCameraStayAsRead() {
        memory.fill(seen(PHOTO, "1", "0.5", "1", "2"))

        assertEquals(seen(PHOTO, null), memory.fill(seen(PHOTO, null)))
        assertEquals(Camera(open = false), memory.fill(Camera(open = false)))
    }
}
