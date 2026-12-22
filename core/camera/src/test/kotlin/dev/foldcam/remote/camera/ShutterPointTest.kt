package dev.foldcam.remote.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShutterPointTest {
    private val point = ShutterPoint(0.5f, 0.9f, 1000, 2000)

    @Test
    fun pointOnTheSameWindowSizeGivesScreenCoordinates() {
        assertEquals(500f to 1900f, point.on(Bounds(0, 100, 1000, 2100)))
    }

    @Test
    fun pointFromAnotherScreenSizeIsIgnored() {
        assertNull(point.on(Bounds(0, 0, 2000, 2000)))
    }
}
