package dev.foldcam.remote.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneScenesTest {
    @Test
    fun everyPhaseAndScreenHasAScene() {
        val states = phoneScenes(foldable = true).values
        val screens = states.map { it.screen }
        val phases = states.filter { it.screen == PhoneScreen.SessionPanel }.map { it.session.phase }.toSet()
        assertEquals(SessionPhase.entries.toSet(), phases)
        assertTrue(screens.any { it is PhoneScreen.Onboarding })
        assertTrue(screens.any { it is PhoneScreen.Pairing })
        assertTrue(screens.any { it is PhoneScreen.Calibrate })
    }

    @Test
    fun scenesForNonFoldableHaveNoPosture() {
        val postures =
            phoneScenes(foldable = false).values.mapNotNull {
                (it.screen as? PhoneScreen.Calibrate)?.calibration?.posture ?: it.session.posture
            }
        assertTrue(postures.isEmpty())
    }
}
