package dev.foldcam.remote.wear.ui.state

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchScenesTest {
    @Test
    fun everyWatchStateHasAScene() {
        val shown = watchScenes.values.map { it::class }.toSet()
        // Daftar ditulis eksplisit: sealedSubclasses butuh kotlin-reflect.
        val all =
            setOf(
                WatchUiState.Unpaired::class,
                WatchUiState.Pairing::class,
                WatchUiState.Connecting::class,
                WatchUiState.Ready::class,
                WatchUiState.Disconnected::class,
            )
        assertEquals(all, shown)
    }
}
