package dev.foldcam.remote.wear.ui.state

import dev.foldcam.remote.design.TransportKind
import dev.foldcam.remote.protocol.ControlMessage

enum class CaptureMode { PHOTO, VIDEO, PORTRAIT, OTHER }

enum class TimerSetting(
    val seconds: Int,
) {
    OFF(seconds = 0),
    S3(seconds = 3),
}

enum class FailReason { CAMERA_NOT_FOREGROUND, NO_REPLY, PRESS_FAILED, NOT_CHANGED, SERVICE_OFF, CALIBRATING, COVERED, LENS_HIDDEN }

/** Kontrol yang belum punya fungsi nyata disembunyikan oleh sumber data asli. */
enum class Feature { TIMER, MODE, LENS }

/** Yang diminta jam dari kamera HP. */
sealed interface CameraRequest {
    data object Photo : CameraRequest

    data class Record(
        val on: Boolean,
    ) : CameraRequest

    data class Mode(
        val mode: CaptureMode,
    ) : CameraRequest

    /** [lens] adalah label di layar, misalnya "0.5×". */
    data class Lens(
        val lens: String,
    ) : CameraRequest
}

sealed interface ShotFeedback {
    data class Pending(
        val id: Int,
        val request: CameraRequest = CameraRequest.Photo,
    ) : ShotFeedback

    data class Taken(
        val id: Int,
    ) : ShotFeedback

    data class Failed(
        val id: Int,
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
    val shotCount: Int = 0,
    val features: Set<Feature> = Feature.entries.toSet(),
    val cameraOpen: Boolean = true,
    /** Kamera tidak terbaca karena aksesibilitas FoldCam di HP mati. */
    val serviceOff: Boolean = false,
) {
    private val asked get() = (shot as? ShotFeedback.Pending)?.request

    /** Tujuan langsung tampil selagi HP belum menjawab; gagal berarti kembali ke yang sebenarnya. */
    val shownMode: CaptureMode get() = (asked as? CameraRequest.Mode)?.mode ?: mode
    val shownLens: String get() = (asked as? CameraRequest.Lens)?.lens ?: lens
}

private const val LOW_BATTERY = 20

/** Persen baterai HP bila perlu ditampilkan; 0 berarti HP belum melaporkannya. */
val Viewfinder.lowBattery: Int?
    get() = phoneBattery.takeIf { it in 1..LOW_BATTERY }

enum class LinkProblem { LINK_LOST, CONNECT_FAILED, SESSION_ENDED, UPDATE_NEEDED }

sealed interface WatchUiState {
    data object Unpaired : WatchUiState

    data class Pairing(
        val code: String,
        /** Cocok sudah ditekan; menunggu HP. */
        val waiting: Boolean = false,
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
        val problem: LinkProblem = LinkProblem.LINK_LOST,
        /** Sambungan putus saat menunggu hasil jepretan: foto bisa jadi terambil, bisa tidak. */
        val shotUnconfirmed: Boolean = false,
        /** Jam sedang mencoba sendiri. */
        val retrying: Boolean = false,
        /** Perintah rekam belum dijawab saat putus: rekaman di HP bisa jalan, bisa tidak. */
        val recordingUnconfirmed: Boolean = false,
    ) : WatchUiState
}

private const val PAIRING_HOLD_MS = 120_000L

/** Batas menahan layar menyala; null berarti tidak ditahan. */
val WatchUiState.screenHoldMs: Long?
    get() =
        when (this) {
            is WatchUiState.Ready -> Long.MAX_VALUE
            // Layar yang mati menutup aplikasi, dan itu membatalkan pairing.
            is WatchUiState.Pairing -> PAIRING_HOLD_MS
            else -> null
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

    /** HP juga sudah setuju dan kunci tersimpan. */
    data object Paired : WatchAction

    /** Aplikasi ditinggalkan; sambungan ditutup sampai dibuka lagi. */
    data object Suspended : WatchAction

    data class Retrying(
        val active: Boolean,
    ) : WatchAction

    /** Tidak ada HP terpasang dan tidak ada yang menawarkan kode. */
    data object NotPaired : WatchAction

    /** Sambungan berakhir dengan sebab yang diketahui. */
    data class LinkEnded(
        val problem: LinkProblem,
    ) : WatchAction

    data object LinkLost : WatchAction

    data object Reconnect : WatchAction

    /** [view] adalah keadaan yang dilaporkan HP; null berarti pakai yang terakhir. */
    data class Connected(
        val view: Viewfinder? = null,
    ) : WatchAction

    data class ShotResult(
        val id: Int,
        val failure: FailReason?,
    ) : WatchAction

    /** Keadaan kamera yang dilaporkan HP. */
    data class CameraRead(
        val camera: ControlMessage.Camera,
    ) : WatchAction

    /** Angka yang berubah selama preview; null berarti tidak berubah. */
    data class Stats(
        val fps: Int? = null,
        val phoneBattery: Int? = null,
        val transport: TransportKind? = null,
    ) : WatchAction

    data class PairingOffered(
        val code: String,
    ) : WatchAction
}
