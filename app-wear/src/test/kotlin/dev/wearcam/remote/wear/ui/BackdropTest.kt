package dev.wearcam.remote.wear.ui

import dev.wearcam.remote.wear.ui.screens.lastFrameBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropTest {
    /** Frame terakhir bisa berisi layar recent apps, jadi tidak boleh terlihat sesudah HP meninggalkan kamera. */
    @Test
    fun aClosedCameraHidesTheLastFrame() {
        assertEquals(1f, lastFrameBackdrop(cameraOpen = false).alpha)
    }

    @Test
    fun aLostLinkKeepsTheCameraFrameVisible() {
        assertTrue(lastFrameBackdrop(cameraOpen = true).alpha < 1f)
    }
}
