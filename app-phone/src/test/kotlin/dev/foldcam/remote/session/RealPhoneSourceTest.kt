package dev.foldcam.remote.session

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.ui.state.PhoneAction
import dev.foldcam.remote.ui.state.PhoneScreen
import dev.foldcam.remote.ui.state.SessionPhase
import dev.foldcam.remote.ui.state.Step
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RealPhoneSourceTest {
    private val manager = SessionManager()
    private val calls = mutableListOf<String>()
    private val effects =
        object : PhoneEffects {
            override fun grant(step: Step) {
                calls += "grant $step"
            }

            override fun startSession() {
                calls += "start"
            }

            override fun endSession() {
                calls += "end"
            }
        }
    private val scope = TestScope(UnconfinedTestDispatcher()).backgroundScope
    private val source = RealPhoneSource(scope, manager.state, foldable = false).also { it.effects = effects }
    private val screen get() = source.state.value.screen

    private fun granted(steps: Set<Step>) = source.dispatch(PhoneAction.PermissionsRead(steps))

    @Test
    fun permissionsReadPicksFirstMissingStep() {
        val some = setOf(Step.SCREEN_CAPTURE, Step.NOTIFICATIONS)
        granted(some)
        assertEquals(PhoneScreen.Onboarding(Step.ACCESSIBILITY, some), screen)

        source.dispatch(PhoneAction.GrantStep)
        assertEquals(listOf("grant ACCESSIBILITY"), calls)

        granted(Step.entries.toSet())
        assertEquals(PhoneScreen.SessionPanel, screen)
    }

    @Test
    fun revokedPermissionReturnsToItsStep() {
        granted(Step.entries.toSet())

        val left = Step.entries.toSet() - Step.BLUETOOTH
        granted(left)

        assertEquals(PhoneScreen.Onboarding(Step.BLUETOOTH, left), screen)
    }

    @Test
    fun deniedCaptureLeavesSessionOff() {
        granted(Step.entries.toSet())

        source.dispatch(PhoneAction.StartSession)
        source.dispatch(PhoneAction.StartSession)

        assertEquals(SessionPhase.IDLE, source.state.value.session.phase)
        assertEquals(listOf("start", "start"), calls)
    }

    @Test
    fun panelFollowsTheSessionManagerAndHidesUnbuiltFeatures() {
        granted(Step.entries.toSet())
        val features = source.state.value.features
        assertTrue(features.isEmpty())

        manager.captureStarted()
        assertEquals(SessionPhase.CONNECTING, source.state.value.session.phase)

        manager.watchAttached(TransportKind.WIFI)
        manager.previewRate(27)
        val session = source.state.value.session
        assertEquals(SessionPhase.STREAMING, session.phase)
        assertEquals(TransportKind.WIFI, session.transport)
        assertEquals(27, session.fps)
    }
}
