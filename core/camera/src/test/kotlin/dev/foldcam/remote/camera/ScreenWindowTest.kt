package dev.foldcam.remote.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CAMERA_ID = 7
private val CAMERA = ScreenWindow(CAMERA_ID, layer = 1, Bounds(0, 0, 1000, 2000))
private val BANNER = ScreenWindow(9, layer = 3, Bounds(0, 0, 1000, 300))
private val BEHIND = ScreenWindow(4, layer = 0, Bounds(0, 0, 1000, 2000))

class ScreenWindowTest {
    @Test
    fun aTapReachesTheCameraWhenNothingIsOverThePoint() {
        assertTrue(reaches(500f, 1800f, CAMERA_ID, listOf(BEHIND, CAMERA, BANNER)))
        assertTrue(reaches(500f, 1800f, CAMERA_ID, emptyList()))
    }

    @Test
    fun aWindowDrawnOverThePointBlocksTheTap() {
        assertFalse(reaches(500f, 100f, CAMERA_ID, listOf(CAMERA, BANNER)))
        assertFalse(reaches(500f, 1800f, CAMERA_ID, listOf(CAMERA, ScreenWindow(11, 2, Bounds(400, 1700, 900, 1900)))))
    }
}
