package dev.wearcam.remote.session

import dev.wearcam.remote.design.TransportKind
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionManagerTest {
    private val manager = SessionManager()
    private val state get() = manager.state.value

    @Test
    fun illegalTransitionsAreIgnored() {
        manager.watchAttached(TransportKind.WIFI)
        manager.watchDetached()
        manager.previewRate(20)
        manager.captureStopped()
        assertEquals(SessionState.Idle, state)

        manager.captureStarted()
        manager.watchDetached()
        manager.previewRate(20)
        assertEquals(SessionState.Waiting, state)

        manager.watchAttached(TransportKind.WIFI)
        manager.captureStarted()
        assertEquals(SessionState.Streaming(TransportKind.WIFI, 0), state)
    }

    @Test
    fun watchDetachReturnsToWaiting() {
        manager.captureStarted()
        manager.watchAttached(TransportKind.BLUETOOTH)
        manager.previewRate(14)
        assertEquals(SessionState.Streaming(TransportKind.BLUETOOTH, 14), state)

        manager.watchDetached()

        assertEquals(SessionState.Waiting, state)
        manager.captureStopped()
        assertEquals(SessionState.Idle, state)
    }

    /** Gerbang frame tertutup sampai terbukti kamera di depan, jadi status "tampil" juga. */
    @Test
    fun streamingShowsNothingUntilTheCameraIsInFront() {
        manager.captureStarted()
        manager.watchAttached(TransportKind.WIFI)
        assertEquals(false, (state as SessionState.Streaming).showing)

        manager.cameraInFront(true)
        assertEquals(true, (state as SessionState.Streaming).showing)

        manager.cameraInFront(false)
        assertEquals(false, (state as SessionState.Streaming).showing)
    }

    @Test
    fun aWatchThatConnectsLaterInheritsTheCameraState() {
        manager.captureStarted()
        manager.cameraInFront(true)
        assertEquals(SessionState.Waiting, state)

        manager.watchAttached(TransportKind.WIFI)
        assertEquals(true, (state as SessionState.Streaming).showing)

        manager.captureStopped()
        manager.captureStarted()
        manager.watchAttached(TransportKind.WIFI)
        assertEquals(false, (state as SessionState.Streaming).showing)
    }
}
