package dev.foldcam.remote.session

import dev.foldcam.remote.design.TransportKind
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
}
