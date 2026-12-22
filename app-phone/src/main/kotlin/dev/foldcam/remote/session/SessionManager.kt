package dev.foldcam.remote.session

import dev.foldcam.remote.design.TransportKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SessionState {
    data object Idle : SessionState

    /** Layar sudah dibagikan, jam belum menerima preview. */
    data object Waiting : SessionState

    data class Streaming(
        val transport: TransportKind,
        val fps: Int,
    ) : SessionState
}

/** Sumber kebenaran status sesi; transisi yang tidak sah diabaikan. Aman dipanggil dari thread mana pun. */
@Singleton
class SessionManager
    @Inject
    constructor() {
        private val current = MutableStateFlow<SessionState>(SessionState.Idle)
        val state: StateFlow<SessionState> = current

        fun captureStarted() = current.update { if (it == SessionState.Idle) SessionState.Waiting else it }

        fun watchAttached(transport: TransportKind) =
            current.update { if (it == SessionState.Idle) it else SessionState.Streaming(transport, 0) }

        fun watchDetached() = current.update { if (it is SessionState.Streaming) SessionState.Waiting else it }

        fun previewRate(fps: Int) = current.update { if (it is SessionState.Streaming) it.copy(fps = fps) else it }

        fun captureStopped() = current.update { SessionState.Idle }
    }
