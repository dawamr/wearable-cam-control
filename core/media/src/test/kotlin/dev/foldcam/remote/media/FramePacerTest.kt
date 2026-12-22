package dev.foldcam.remote.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePacerTest {
    @Test
    fun capsA120HzSourceAt30Fps() {
        val pacer = FramePacer(30)
        val accepted = (0 until 120).count { pacer.shouldRender(it * 8_333_333L) }
        assertTrue("accepted $accepted", accepted in 29..31)
    }

    @Test
    fun keepsEveryFrameOfASlowerSource() {
        val pacer = FramePacer(30)
        assertEquals(20, (0 until 20).count { pacer.shouldRender(it * 50_000_000L) })
    }
}
