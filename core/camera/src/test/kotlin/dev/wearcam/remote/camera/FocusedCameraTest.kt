package dev.wearcam.remote.camera

import org.junit.Assert.assertEquals
import org.junit.Test

private const val CAMERA = "com.flyme.bxcamera"
private const val LAUNCHER = "com.meizu.flyme.launcher"

/** Gambar hanya boleh keluar selagi jendela yang memegang fokus milik kamera. */
class FocusedCameraTest {
    private fun window(
        focused: Boolean,
        owner: String?,
    ) = SeenWindow(focused) { owner }

    @Test
    fun aFocusedCameraWindowIsInFront() {
        assertEquals(true, cameraHasFocus(listOf(window(false, null), window(true, CAMERA))))
    }

    /** Teramati di Meizu: selagi menuju recent apps jendela kamera masih "aktif" tetapi sudah tanpa fokus. */
    @Test
    fun aCameraThatLostFocusToTheRecentAppsGestureIsNot() {
        assertEquals(false, cameraHasFocus(listOf(window(false, null), window(false, CAMERA))))
    }

    @Test
    fun anotherAppWithFocusOverTheCameraHidesIt() {
        assertEquals(false, cameraHasFocus(listOf(window(true, LAUNCHER), window(false, CAMERA))))
    }

    @Test
    fun anUnreadableOrMissingFocusedWindowIsNotTheCamera() {
        assertEquals(false, cameraHasFocus(listOf(window(true, null))))
        assertEquals(false, cameraHasFocus(emptyList()))
    }

    @Test
    fun onlyTheFocusedWindowIsAskedForItsOwner() {
        val unfocused = SeenWindow(false) { error("isi jendela lain tidak boleh dibaca") }

        assertEquals(true, cameraHasFocus(listOf(unfocused, window(true, CAMERA))))
    }
}
