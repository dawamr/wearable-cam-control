package dev.foldcam.remote.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneScenesTest {
    @Test
    fun everyPhaseAndScreenHasAScene() {
        val screens = phoneScenes(foldable = true).values.map { it.screen }
        val phases = screens.filterIsInstance<PhoneScreen.SessionPanel>().map { it.session.phase }.toSet()
        assertEquals(SessionPhase.entries.toSet(), phases)
        assertTrue(screens.any { it is PhoneScreen.Onboarding })
        assertTrue(screens.any { it is PhoneScreen.Pairing })
        assertTrue(screens.any { it is PhoneScreen.Calibrate })
    }

    @Test
    fun scenesForNonFoldableHaveNoPosture() {
        val postures =
            phoneScenes(foldable = false).values.mapNotNull {
                when (val screen = it.screen) {
                    is PhoneScreen.SessionPanel -> screen.session.posture
                    is PhoneScreen.Calibrate -> screen.calibration.posture
                    else -> null
                }
            }
        assertTrue(postures.isEmpty())
    }
}
