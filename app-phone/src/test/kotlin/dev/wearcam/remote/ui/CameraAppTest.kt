package dev.wearcam.remote.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraAppTest {
    private val tried = mutableListOf<String?>()

    private fun start(installed: String?): (String?) -> Boolean =
        { target ->
            tried += target
            target == installed
        }

    /** Dua aplikasi kamera tanpa bawaan memunculkan pemilih, dan kamera lain tidak bisa dikendalikan. */
    @Test
    fun aKnownCameraIsOpenedByNameNotThroughTheChooser() {
        assertTrue(startFirstCamera(start("com.flyme.bxcamera")))

        assertEquals("com.flyme.bxcamera", tried.last())
        assertFalse(null in tried)
    }

    @Test
    fun withoutAKnownCameraTheSystemChooses() {
        assertTrue(startFirstCamera(start(null)))

        assertEquals(null, tried.last())
    }

    @Test
    fun nothingToOpenIsReported() {
        assertFalse(startFirstCamera(start("tidak.terpasang")))
    }
}
