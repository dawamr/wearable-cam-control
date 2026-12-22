package dev.foldcam.remote.ui.state

import dev.foldcam.remote.design.TransportKind

enum class Step { SCREEN_CAPTURE, ACCESSIBILITY, NOTIFICATIONS, BLUETOOTH, BACKGROUND }

enum class Posture { CLOSED, FLEX, OPEN }

enum class SessionPhase { IDLE, CONNECTING, STREAMING, RECORDING, RECONNECTING }

data class Session(
    val phase: SessionPhase,
    val transport: TransportKind?,
    val fps: Int?,
    val latencyMs: Int?,
    val posture: Posture?,
    val watchName: String,
)

data class Marker(
    val id: String,
    val x: Float,
    val y: Float,
)

data class Calibration(
    val markers: List<Marker>,
    val posture: Posture?,
)

sealed interface PhoneScreen {
    data class Onboarding(
        val step: Step,
        val granted: Set<Step> = emptySet(),
    ) : PhoneScreen

    data class Pairing(
        /** Kode permintaan yang sedang tampil; null selama belum ada jam yang meminta. */
        val code: String?,
        val secondsLeft: Int,
        val watchName: String?,
        /** Pasangkan sudah ditekan; menunggu jam setuju. */
        val waiting: Boolean = false,
    ) : PhoneScreen

    data object SessionPanel : PhoneScreen

    data class Calibrate(
        val calibration: Calibration,
    ) : PhoneScreen
}

/** Bagian UI yang belum punya fungsi nyata disembunyikan oleh sumber data asli. */
enum class Feature { PAIRING, CALIBRATION }

data class PhoneUiState(
    val screen: PhoneScreen,
    val foldable: Boolean,
    val session: Session = demoSession(SessionPhase.IDLE, foldable),
    val savedMarkers: Map<Posture?, List<Marker>> = emptyMap(),
    val features: Set<Feature> = Feature.entries.toSet(),
    /** Nama jam yang dipasangkan; null berarti belum ada. */
    val pairedWatch: String? = null,
)

sealed interface PhoneAction {
    data object GrantStep : PhoneAction

    /** Izin yang saat ini dimiliki menurut sistem. */
    data class PermissionsRead(
        val granted: Set<Step>,
    ) : PhoneAction

    data class SessionChanged(
        val session: Session,
    ) : PhoneAction

    data class WatchFound(
        val name: String,
        val code: String,
    ) : PhoneAction

    /** Jam yang meminta pairing pergi sebelum selesai. */
    data object WatchLost : PhoneAction

    data class PairedChanged(
        val watchName: String?,
    ) : PhoneAction

    data object ForgetWatch : PhoneAction

    data object Pair : PhoneAction

    data object SearchAgain : PhoneAction

    data object Tick : PhoneAction

    data object StartSession : PhoneAction

    data object Connected : PhoneAction

    data object EndSession : PhoneAction

    data object OpenCalibration : PhoneAction

    data class MoveMarker(
        val id: String,
        val x: Float,
        val y: Float,
    ) : PhoneAction

    data class SelectPosture(
        val posture: Posture,
    ) : PhoneAction

    data object SaveCalibration : PhoneAction

    data object Back : PhoneAction
}
