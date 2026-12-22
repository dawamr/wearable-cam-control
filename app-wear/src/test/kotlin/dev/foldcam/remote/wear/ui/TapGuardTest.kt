package dev.foldcam.remote.wear.ui

import dev.foldcam.remote.design.Reveals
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

    @Test
    fun aKeyReturningToItsFirstValueIsGuardedToo() {
        // Mulai lalu stop: "merekam" kembali false, dan tap kedua di Stop tidak boleh merekam lagi.
        val reveals = Reveals(guardFirst = false)

        assertTrue(acceptsTap(reveals.next(nowMs = 10_000), nowMs = 10_000))
        assertFalse(acceptsTap(reveals.next(nowMs = 20_000), nowMs = 20_250))
        assertFalse(acceptsTap(reveals.next(nowMs = 30_000), nowMs = 30_250))
    }

    @Test
    fun aControlThatItselfCameFromATapIsGuardedFromTheStart() {
        assertFalse(acceptsTap(Reveals(guardFirst = true).next(nowMs = 10_000), nowMs = 10_250))
    }
}
