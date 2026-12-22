package dev.foldcam.remote.wear.ui

import dev.foldcam.remote.design.acceptsTap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapGuardTest {
    @Test
    fun aControlThatJustAppearedIgnoresTheSecondTapOfADoubleTap() {
        assertFalse(acceptsTap(revealedAtMs = 10_000, nowMs = 10_250))
        assertTrue(acceptsTap(revealedAtMs = 10_000, nowMs = 10_600))
    }
}
