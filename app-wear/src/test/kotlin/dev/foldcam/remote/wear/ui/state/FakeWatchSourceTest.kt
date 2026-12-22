package dev.foldcam.remote.wear.ui.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FakeWatchSourceTest {
    private fun WatchSource.view() = (state.value as WatchUiState.Ready).view

    @Test
    fun tickerCountsDownOncePerSecond() =
        runTest {
            val source = FakeWatchSource(backgroundScope, WatchUiState.Ready(defaultViewfinder.copy(timer = TimerSetting.S3)))
            source.dispatch(WatchAction.Shutter)
            runCurrent()
            advanceTimeBy(1_001)
            assertEquals(2, source.view().countdown)
            advanceTimeBy(2_000)
            advanceTimeBy(200)
            assertEquals(ShotFeedback.Taken(1), source.view().shot)
        }

    @Test
    fun shotFeedbackClearsItself() =
        runTest {
            val source = FakeWatchSource(backgroundScope, WatchUiState.Ready(defaultViewfinder))
            source.dispatch(WatchAction.Shutter)
            runCurrent()
            advanceTimeBy(1_800)
            assertNull(source.view().shot)
        }

    @Test
    fun reconnectingFinishesByItself() =
        runTest {
            val source = FakeWatchSource(backgroundScope, WatchUiState.Disconnected(defaultViewfinder))
            source.dispatch(WatchAction.Reconnect)
            advanceTimeBy(1_501)
            assertEquals(WatchUiState.Ready(defaultViewfinder), source.state.value)
        }

    @Test
    fun videoRecordingStartsAndTicks() =
        runTest {
            val source = FakeWatchSource(backgroundScope, WatchUiState.Ready(defaultViewfinder.copy(mode = CaptureMode.VIDEO)))
            source.dispatch(WatchAction.Shutter)
            runCurrent()
            advanceTimeBy(1_400)
            assertEquals(1, source.view().recordingSeconds)
        }

    @Test
    fun aClosedCameraFreezesTheClock() =
        runTest {
            val closed = defaultViewfinder.copy(mode = CaptureMode.VIDEO, recordingSeconds = 9, cameraOpen = false)
            val source = FakeWatchSource(backgroundScope, WatchUiState.Ready(closed))
            advanceTimeBy(5_000)
            assertEquals(9, source.view().recordingSeconds)
        }
}
