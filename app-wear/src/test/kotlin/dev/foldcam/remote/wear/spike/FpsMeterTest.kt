package dev.foldcam.remote.wear.spike

import org.junit.Assert.assertEquals
import org.junit.Test

class FpsMeterTest {
    private val meter = FpsMeter().apply { for (t in 0L..2000L step 100L) onFrame(t) }

    @Test
    fun countsFramesOfTheLastSecondAndTheWholeRun() {
        assertEquals(10, meter.currentFps(2000))
        assertEquals(10.0, meter.averageFps(2000), 0.001)
    }

    @Test
    fun stallLowersBothNumbers() {
        assertEquals(0, meter.currentFps(4000))
        assertEquals(5.0, meter.averageFps(4000), 0.001)
    }

    @Test
    fun noFramesMeansZero() {
        assertEquals(0.0, FpsMeter().averageFps(1000), 0.001)
    }
}
