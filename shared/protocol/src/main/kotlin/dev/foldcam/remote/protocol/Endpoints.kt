package dev.foldcam.remote.protocol

import java.util.UUID

object Endpoints {
    const val VIDEO_TCP_PORT = 47800
    const val CONTROL_TCP_PORT = 47801
    val CONTROL_UUID: UUID = UUID.fromString("6f1d0f3e-8a52-4c47-9c1b-2f0e7a51c001")
    val VIDEO_UUID: UUID = UUID.fromString("6f1d0f3e-8a52-4c47-9c1b-2f0e7a51c002")
    val PAIRING_UUID: UUID = UUID.fromString("6f1d0f3e-8a52-4c47-9c1b-2f0e7a51c003")
}

enum class VideoProfile(
    val side: Int,
    val bitrate: Int,
    val fps: Int,
) {
    WIFI(side = 432, bitrate = 2_000_000, fps = 30),
    BLUETOOTH(side = 360, bitrate = 800_000, fps = 15),
}
