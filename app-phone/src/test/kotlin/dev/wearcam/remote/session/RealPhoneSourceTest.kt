package dev.wearcam.remote.session

import dev.wearcam.remote.camera.ShutterPoint
import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.transport.PairedWatch
import dev.wearcam.remote.ui.state.Feature
import dev.wearcam.remote.ui.state.PhoneAction
import dev.wearcam.remote.ui.state.PhoneScreen
import dev.wearcam.remote.ui.state.SessionPhase
import dev.wearcam.remote.ui.state.Step
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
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

private class MemoryCalibrationStore : CalibrationStore {
    private val current = MutableStateFlow<ShutterPoint?>(null)
    override val point: StateFlow<ShutterPoint?> = current

    override fun save(point: ShutterPoint) {
        current.value = point
    }

    override fun clear() {
        current.value = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RealPhoneSourceTest {
    private class Door(
        val events: PairingEvents,
    ) : PairingDoor {
        val confirmed = mutableListOf<String>()
        var closed = false

        override fun confirm(code: String) {
            confirmed += code
        }

        override fun close() {
            closed = true
        }
    }

    private val manager = SessionManager()
    private val calibration = MemoryCalibrationStore()
    private val registry = MemoryWatchRegistry()
    private val calls = mutableListOf<String>()
    private val effects =
        object : PhoneEffects {
            override fun answer(
                step: Step,
                allow: Boolean,
            ) {
                calls += if (allow) "grant $step" else "skip $step"
            }

            override fun startSession() {
                calls += "start"
            }

            override fun endSession() {
                pairedAtEnd = registry.watch.value
                calls += "end"
            }

            override fun openCamera() {
                calls += "camera"
            }

            override fun startPairing() {
                calls += "bluetooth"
            }

            override fun calibrate() {
                calls += "calibrate"
            }
        }
    private val doors = mutableListOf<Door>()
    private var radio = true

    /** Jam yang masih terpasang saat sesi diminta berakhir. */
    private var pairedAtEnd: PairedWatch? = null
    private val test = TestScope(UnconfinedTestDispatcher())
    private val source by lazy {
        RealPhoneSource(
            test.backgroundScope,
            manager.state,
            foldable = false,
            registry = registry,
            calibration = calibration,
            openDoor = { events -> if (radio) Door(events).also(doors::add) else null },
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
    fun skippingTheBackgroundStepCanBeUndoneFromThePanel() {
        registry.save(watch)
        val rest = Step.entries.toSet() - Step.BACKGROUND
        granted(rest)

        source.dispatch(PhoneAction.SkipStep)
        source.dispatch(PhoneAction.PermissionsRead(rest, skipped = setOf(Step.BACKGROUND)))
        assertEquals(PhoneScreen.SessionPanel, screen)
        source.dispatch(PhoneAction.AllowBackground)

        assertEquals(listOf("skip BACKGROUND", "grant BACKGROUND"), calls)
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
        assertEquals(setOf(Feature.PAIRING, Feature.CALIBRATION), source.state.value.features)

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
    fun panelSaysThePreviewIsPausedWhileTheCameraIsNotInFront() {
        registry.save(watch)
        granted()
        manager.captureStarted()
        assertEquals(false, source.state.value.session.paused)

        manager.watchAttached(TransportKind.WIFI)
        assertEquals(true, source.state.value.session.paused)

        manager.cameraInFront(true)
        assertEquals(false, source.state.value.session.paused)
    }

    @Test
    fun listensOnlyWhileTheVisiblePairingScreenHasSecondsLeft() {
        source.visible(true)
        assertEquals(0, doors.size)

        granted()
        assertNull("belum ada jam yang meminta, jadi belum ada kode", pairing.code)
        assertEquals(1, doors.size)

        source.visible(false)
        assertEquals(true, doors.single().closed)
        source.visible(true)
        assertEquals(2, doors.size)

        seconds(121)
        assertEquals(0, pairing.secondsLeft)
        assertEquals(true, doors.last().closed)
        assertEquals(2, doors.size)
    }

    @Test
    fun searchAgainOpensAFreshDoor() {
        granted()
        doors.single().events.found("Jam", "111111")

        source.dispatch(PhoneAction.SearchAgain)

        assertEquals(listOf(true, false), doors.map { it.closed })
        assertEquals(PhoneScreen.Pairing(null, 120, null), screen)
    }

    @Test
    fun pairingStoresTheWatchAndOpensThePanel() {
        granted()
        doors.single().events.found("Galaxy Watch7", "111111")
        assertEquals("111111" to "Galaxy Watch7", pairing.code to pairing.watchName)

        source.dispatch(PhoneAction.Pair)
        source.dispatch(PhoneAction.Pair)
        assertEquals(listOf("111111"), doors.single().confirmed)
        assertNull("kunci disimpan sesudah jam setuju", registry.watch.value)

        doors.single().events.paired(watch)

        assertSame(watch, registry.watch.value)
        assertEquals(PhoneScreen.SessionPanel, screen)
        assertEquals(true, doors.single().closed)
    }

    @Test
    fun aWatchThatLeavesPutsTheScreenBackToSearching() {
        granted()
        doors.single().events.found("Jam", "111111")
        source.dispatch(PhoneAction.Pair)

        doors.single().events.lost()

        assertEquals(null to false, pairing.watchName to pairing.waiting)
    }

    @Test
    fun leavingTheAppDropsTheWatchThatWasFound() {
        granted()
        doors.single().events.found("Jam", "111111")
        source.dispatch(PhoneAction.Pair)

        source.visible(false)

        assertEquals(null to false, pairing.watchName to pairing.waiting)
    }

    @Test
    fun aClosedDoorCannotChangeTheScreen() {
        granted()
        source.dispatch(PhoneAction.SearchAgain)

        doors.first().events.found("Jam lama", "111111")

        assertNull(pairing.watchName)
    }

    @Test
    fun forgetWatchReturnsToPairing() {
        registry.save(watch)
        granted()

        source.dispatch(PhoneAction.ForgetWatch)

        assertNull(registry.watch.value)
        assertEquals(PhoneScreen.Pairing(null, 120, null), screen)
        assertEquals(1, doors.size)
    }

    @Test
    fun bluetoothOffAsksOnceToTurnItOn() {
        radio = false
        granted()
        seconds(5)

        assertEquals(listOf("bluetooth"), calls)

        radio = true
        source.dispatch(PhoneAction.SearchAgain)
        assertEquals(1, doors.size)
    }

    private fun openCalibration() {
        registry.save(watch)
        granted()
        source.dispatch(PhoneAction.OpenCalibration)
    }

    @Test
    fun startingCalibrationAsksTheActivity() {
        openCalibration()
        assertEquals(PhoneScreen.Calibrate(calibrated = false), screen)

        source.dispatch(PhoneAction.StartCalibration)

        assertEquals(listOf("calibrate"), calls)
        source.dispatch(PhoneAction.Back)
        assertEquals(PhoneScreen.SessionPanel, screen)
    }

    @Test
    fun aSavedPointShowsAsCalibrated() {
        openCalibration()

        calibration.save(ShutterPoint(0.5f, 0.9f, 1000, 2000))

        assertEquals(PhoneScreen.Calibrate(calibrated = true), screen)
    }

    @Test
    fun clearingEmptiesTheStore() {
        calibration.save(ShutterPoint(0.5f, 0.9f, 1000, 2000))
        openCalibration()
        assertEquals(PhoneScreen.Calibrate(calibrated = true), screen)

        source.dispatch(PhoneAction.ClearCalibration)

        assertNull(calibration.point.value)
        assertEquals(PhoneScreen.Calibrate(calibrated = false), screen)
    }

    @Test
    fun forgettingDuringASessionEndsItFirst() {
        registry.save(watch)
        granted()
        manager.captureStarted()

        source.dispatch(PhoneAction.ForgetWatch)

        assertEquals(listOf("end"), calls)
        assertSame(watch, pairedAtEnd)
        assertNull(registry.watch.value)
    }

    @Test
    fun forgettingWithoutASessionEndsNothing() {
        registry.save(watch)
        granted()

        source.dispatch(PhoneAction.ForgetWatch)

        assertEquals(emptyList<String>(), calls)
        assertNull(registry.watch.value)
    }

    private fun foundAWatch() {
        granted()
        doors.single().events.found("Jam", "111111")
    }

    @Test
    fun bluetoothTurningOffRemovesTheCode() {
        foundAWatch()

        source.dispatch(PhoneAction.BluetoothChanged(false))

        assertEquals(true, doors.single().closed)
        assertEquals(PhoneScreen.Pairing(null, 120, null, bluetoothOff = true), screen)
        seconds(5)
        assertEquals(120, pairing.secondsLeft)
        assertEquals(1, doors.size)
    }

    @Test
    fun bluetoothComingBackReopensPairing() {
        foundAWatch()
        source.dispatch(PhoneAction.BluetoothChanged(false))

        source.dispatch(PhoneAction.BluetoothChanged(true))

        assertEquals(listOf(true, false), doors.map { it.closed })
        assertEquals(PhoneScreen.Pairing(null, 120, null), screen)
    }

    @Test
    fun refusingBluetoothAsksOnce() {
        radio = false
        granted()
        seconds(5)
        source.dispatch(PhoneAction.BluetoothChanged(false))

        assertEquals(listOf("bluetooth"), calls)
        assertEquals(true, pairing.bluetoothOff)
    }

    @Test
    fun bluetoothOnDoesNotDisturbAnOpenDoor() {
        foundAWatch()

        source.dispatch(PhoneAction.BluetoothChanged(true))

        assertEquals(false, doors.single().closed)
        assertEquals("111111", pairing.code)
    }

    @Test
    fun openCameraAsksTheActivity() {
        registry.save(watch)
        granted()

        source.dispatch(PhoneAction.OpenCamera)

        assertEquals(listOf("camera"), calls)
    }
}
