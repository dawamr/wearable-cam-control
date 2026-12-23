package dev.wearcam.remote.wear.ui.state

import dev.wearcam.remote.design.TransportKind

private const val SAMPLE_CODE = "482913"

/** Layar yang bisa dibuka langsung di perangkat: `--es scene <nama>`. */
val watchScenes: Map<String, WatchUiState> =
    linkedMapOf(
        "ready" to WatchUiState.Ready(defaultViewfinder),
        "countdown" to WatchUiState.Ready(defaultViewfinder.copy(timer = TimerSetting.S3, countdown = 3)),
        "taken" to WatchUiState.Ready(defaultViewfinder.copy(shot = ShotFeedback.Taken(1))),
        "failed" to WatchUiState.Ready(defaultViewfinder.copy(shot = ShotFeedback.Failed(1, FailReason.CAMERA_NOT_FOREGROUND))),
        "recording" to WatchUiState.Ready(defaultViewfinder.copy(mode = CaptureMode.VIDEO, recordingSeconds = 42)),
        "camera-closed" to
            WatchUiState.Ready(defaultViewfinder.copy(mode = CaptureMode.VIDEO, recordingSeconds = 42, cameraOpen = false)),
        "service-off" to WatchUiState.Ready(defaultViewfinder.copy(cameraOpen = false, serviceOff = true)),
        "other-mode" to WatchUiState.Ready(defaultViewfinder.copy(mode = CaptureMode.OTHER)),
        "ambient" to WatchUiState.Ready(defaultViewfinder.copy(ambient = true)),
        "unpaired" to WatchUiState.Unpaired,
        "pairing" to WatchUiState.Pairing(SAMPLE_CODE),
        "pairing-waiting" to WatchUiState.Pairing(SAMPLE_CODE, waiting = true),
        "connecting" to WatchUiState.Connecting(TransportKind.BLUETOOTH),
        "disconnected" to WatchUiState.Disconnected(defaultViewfinder),
        "reconnecting" to WatchUiState.Disconnected(defaultViewfinder, retrying = true),
        "session-ended" to WatchUiState.Disconnected(defaultViewfinder, LinkProblem.SESSION_ENDED),
        "update" to WatchUiState.Disconnected(defaultViewfinder, LinkProblem.UPDATE_NEEDED),
        "disconnected-recording" to
            WatchUiState.Disconnected(defaultViewfinder.copy(mode = CaptureMode.VIDEO, recordingSeconds = 42)),
        "video" to WatchUiState.Ready(defaultViewfinder.copy(mode = CaptureMode.VIDEO)),
        "bluetooth-low-battery" to
            WatchUiState.Ready(defaultViewfinder.copy(transport = TransportKind.BLUETOOTH, phoneBattery = 15)),
        "shutter-only" to WatchUiState.Ready(defaultViewfinder.copy(features = setOf(Feature.TIMER))),
        "lens-hidden" to WatchUiState.Ready(defaultViewfinder.copy(shot = ShotFeedback.Failed(1, FailReason.LENS_HIDDEN))),
        "disconnected-starting" to
            WatchUiState.Disconnected(defaultViewfinder.copy(mode = CaptureMode.VIDEO), recordingUnconfirmed = true),
    )
