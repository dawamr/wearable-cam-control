package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind

enum class CaptureMode { PHOTO, VIDEO, PORTRAIT }

enum class TimerSetting(
    val seconds: Int,
) {
    OFF(seconds = 0),
    S3(seconds = 3),
    S5(seconds = 5),
    S10(seconds = 10),
}

enum class FailReason { CAMERA_NOT_FOREGROUND, NO_REPLY }

sealed interface ShotFeedback {
    data object Taken : ShotFeedback

    data class Failed(
        val reason: FailReason,
    ) : ShotFeedback
}

data class Viewfinder(
    val transport: TransportKind,
    val fps: Int,
    val phoneBattery: Int,
    val mode: CaptureMode,
    val modes: List<CaptureMode>,
    val lens: String,
    val lenses: List<String>,
    val timer: TimerSetting = TimerSetting.OFF,
    val countdown: Int? = null,
    val recordingSeconds: Int? = null,
    val shot: ShotFeedback? = null,
    val ambient: Boolean = false,
)

sealed interface WatchUiState {
    data object Unpaired : WatchUiState

    data class Pairing(
        val code: String,
    ) : WatchUiState

    data class Connecting(
        val transport: TransportKind,
        val resume: Viewfinder? = null,
    ) : WatchUiState

    data class Ready(
        val view: Viewfinder,
    ) : WatchUiState

    data class Disconnected(
        val last: Viewfinder,
    ) : WatchUiState
}

sealed interface WatchAction {
    data object Shutter : WatchAction

    data object CancelCountdown : WatchAction

    data object Tick : WatchAction

    data object CycleTimer : WatchAction

    data object NextMode : WatchAction

    data object PreviousMode : WatchAction

    data object NextLens : WatchAction

    data object ClearShot : WatchAction

    data object ConfirmPairing : WatchAction

    data object CancelPairing : WatchAction

    data object LinkLost : WatchAction

    data object Reconnect : WatchAction

    data object Connected : WatchAction
}
