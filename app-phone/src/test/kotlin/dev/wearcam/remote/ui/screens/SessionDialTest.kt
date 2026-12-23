package dev.wearcam.remote.ui.screens

import dev.wearcam.remote.R
import dev.wearcam.remote.design.TransportKind
import dev.wearcam.remote.ui.state.Session
import dev.wearcam.remote.ui.state.SessionPhase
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
