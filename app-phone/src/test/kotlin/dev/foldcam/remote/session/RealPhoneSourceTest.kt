package dev.foldcam.remote.session

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.transport.PairedWatch
import dev.foldcam.remote.ui.state.Feature
import dev.foldcam.remote.ui.state.PhoneAction
import dev.foldcam.remote.ui.state.PhoneScreen
import dev.foldcam.remote.ui.state.SessionPhase
import dev.foldcam.remote.ui.state.Step
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

private class MemoryWatchRegistry : WatchRegistry {
    private val current = MutableStateFlow<PairedWatch?>(null)
    override val watch: StateFlow<PairedWatch?> = current

    override fun save(watch: PairedWatch) {
        current.value = watch
    }

    override fun forget() {
        current.value = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RealPhoneSourceTest {
    private class Door(
        val code: String,
        val events: PairingEvents,
    ) : PairingDoor {
        var confirms = 0
        var closed = false

        override fun confirm() {
            confirms++
        }

        override fun close() {
            closed = true
        }
    }

    private val manager = SessionManager()
    private val registry = MemoryWatchRegistry()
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

            override fun startPairing() {
                calls += "bluetooth"
            }
        }
    private val doors = mutableListOf<Door>()
    private var radio = true
    private var codes = 0
    private val test = TestScope(UnconfinedTestDispatcher())
    private val source by lazy {
        RealPhoneSource(
            test.backgroundScope,
            manager.state,
            foldable = false,
            registry = registry,
            openDoor = { code, events -> if (radio) Door(code, events).also(doors::add) else null },
            newCode = { "%06d".format(++codes) },
        ).also {
            it.effects = effects
            it.visible(true)
        }
    }
    private val screen get() = source.state.value.screen
    private val pairing get() = screen as PhoneScreen.Pairing
    private val watch = PairedWatch("w1", "Galaxy Watch7", ByteArray(32))

    private fun granted(steps: Set<Step> = Step.entries.toSet()) = source.dispatch(PhoneAction.PermissionsRead(steps))

    private fun seconds(count: Int) {
        test.advanceTimeBy(count * 1_000L)
        test.runCurrent()
    }

    @Test
    fun permissionsReadPicksFirstMissingStep() {
        registry.save(watch)
        val some = setOf(Step.SCREEN_CAPTURE, Step.NOTIFICATIONS)
        granted(some)
        assertEquals(PhoneScreen.Onboarding(Step.ACCESSIBILITY, some), screen)

        source.dispatch(PhoneAction.GrantStep)
        assertEquals(listOf("grant ACCESSIBILITY"), calls)

        granted()
        assertEquals(PhoneScreen.SessionPanel, screen)
        assertEquals("Galaxy Watch7", source.state.value.pairedWatch)
    }

    @Test
    fun revokedPermissionReturnsToItsStep() {
        registry.save(watch)
        granted()

        val left = Step.entries.toSet() - Step.BLUETOOTH
        granted(left)

        assertEquals(PhoneScreen.Onboarding(Step.BLUETOOTH, left), screen)
    }

    @Test
    fun deniedCaptureLeavesSessionOff() {
        registry.save(watch)
        granted()

        source.dispatch(PhoneAction.StartSession)
        source.dispatch(PhoneAction.StartSession)

        assertEquals(SessionPhase.IDLE, source.state.value.session.phase)
        assertEquals(listOf("start", "start"), calls)
    }

    @Test
    fun panelFollowsTheSessionManagerAndOnlyOffersBuiltFeatures() {
        registry.save(watch)
        granted()
        assertEquals(setOf(Feature.PAIRING), source.state.value.features)

        manager.captureStarted()
        assertEquals(SessionPhase.CONNECTING, source.state.value.session.phase)

        manager.watchAttached(TransportKind.WIFI)
        manager.previewRate(27)
        val session = source.state.value.session
        assertEquals(SessionPhase.STREAMING, session.phase)
        assertEquals(TransportKind.WIFI, session.transport)
        assertEquals(27, session.fps)
    }

    @Test
    fun listensOnlyWhileTheVisiblePairingScreenHasSecondsLeft() {
        source.visible(true)
        assertEquals(0, doors.size)

        granted()
        assertEquals(pairing.code, doors.single().code)

        source.visible(false)
        assertEquals(true, doors.single().closed)
        source.visible(true)
        assertEquals(listOf(pairing.code, pairing.code), doors.map { it.code })

        seconds(121)
        assertEquals(0, pairing.secondsLeft)
        assertEquals(true, doors.last().closed)
        assertEquals(2, doors.size)
    }

    @Test
    fun searchAgainOpensADoorWithANewCode() {
        granted()
        val first = pairing.code

        source.dispatch(PhoneAction.SearchAgain)

        assertNotEquals(first, pairing.code)
        assertEquals(true, doors.first().closed)
        assertEquals(pairing.code, doors.last().code)
    }

    @Test
    fun pairingStoresTheWatchAndOpensThePanel() {
        granted()
        doors.single().events.found("Galaxy Watch7")
        assertEquals("Galaxy Watch7", pairing.watchName)

        source.dispatch(PhoneAction.Pair)
        source.dispatch(PhoneAction.Pair)
        assertEquals(1, doors.single().confirms)
        assertNull("kunci disimpan sesudah jam setuju", registry.watch.value)

        doors.single().events.paired(watch)

        assertSame(watch, registry.watch.value)
        assertEquals(PhoneScreen.SessionPanel, screen)
        assertEquals(true, doors.single().closed)
    }

    @Test
    fun aWatchThatLeavesPutsTheScreenBackToSearching() {
        granted()
        doors.single().events.found("Jam")
        source.dispatch(PhoneAction.Pair)

        doors.single().events.lost()

        assertEquals(null to false, pairing.watchName to pairing.waiting)
    }

    @Test
    fun leavingTheAppDropsTheWatchThatWasFound() {
        granted()
        doors.single().events.found("Jam")
        source.dispatch(PhoneAction.Pair)

        source.visible(false)

        assertEquals(null to false, pairing.watchName to pairing.waiting)
    }

    @Test
    fun aClosedDoorCannotChangeTheScreen() {
        granted()
        source.dispatch(PhoneAction.SearchAgain)

        doors.first().events.found("Jam lama")

        assertNull(pairing.watchName)
    }

    @Test
    fun forgetWatchReturnsToPairingWithAFreshCode() {
        registry.save(watch)
        granted()

        source.dispatch(PhoneAction.ForgetWatch)

        assertNull(registry.watch.value)
        assertEquals(PhoneScreen.Pairing("%06d".format(codes), 120, null), screen)
        assertEquals(pairing.code, doors.single().code)
    }

    @Test
    fun bluetoothOffAsksOnceToTurnItOn() {
        radio = false
        granted()
        seconds(5)

        assertEquals(listOf("bluetooth"), calls)

        radio = true
        source.dispatch(PhoneAction.SearchAgain)
        assertEquals(pairing.code, doors.single().code)
    }
}
