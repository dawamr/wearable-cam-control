package dev.foldcam.remote.session

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameGateTest {
    /** null berarti tidak ada piksel yang keluar dari layar HP. */
    private var shown: String? = null
    private val gate = FrameGate<String> { shown = it }

    @Test
    fun nothingIsSentUntilTheCameraIsKnownToBeInFront() {
        gate.attach("encoder")

        assertEquals(null, shown)
    }

    @Test
    fun framesFlowWhileTheCameraIsInFrontAndStopWhenItLeaves() {
        gate.attach("encoder")

        gate.allow(true)
        assertEquals("encoder", shown)

        gate.allow(false)
        assertEquals(null, shown)
    }

    @Test
    fun aViewerThatJoinsWhileTheCameraIsInFrontGetsFramesAtOnce() {
        gate.allow(true)

        gate.attach("encoder")

        assertEquals("encoder", shown)
    }

    @Test
    fun aViewerThatLeftIsNotBroughtBack() {
        gate.attach("encoder")
        gate.attach(null)

        gate.allow(true)

        assertEquals(null, shown)
    }
}
