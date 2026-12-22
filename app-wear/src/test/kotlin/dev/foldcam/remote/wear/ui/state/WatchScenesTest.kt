package dev.foldcam.remote.wear.ui.state

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchScenesTest {
    @Test
    fun everyWatchStateHasAScene() {
        val shown = watchScenes.values.map { it::class }.toSet()
        assertEquals(WatchUiState::class.sealedSubclasses.size, shown.size)
    }
}
