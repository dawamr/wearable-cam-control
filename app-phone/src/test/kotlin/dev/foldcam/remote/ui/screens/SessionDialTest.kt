package dev.foldcam.remote.ui.screens

import dev.foldcam.remote.R
import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.ui.state.Session
import dev.foldcam.remote.ui.state.SessionPhase
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionDialTest {
    private val streaming = Session(SessionPhase.STREAMING, TransportKind.WIFI, 25, posture = null, watchName = "")

    @Test
    fun aPausedPreviewIsNotCalledShowing() {
        assertEquals(R.string.phase_streaming, streaming.title())
        assertEquals(R.string.phase_paused, streaming.copy(fps = 0, paused = true).title())
    }
}
