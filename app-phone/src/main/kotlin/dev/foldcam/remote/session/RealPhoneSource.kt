package dev.foldcam.remote.session

import dev.foldcam.remote.ui.state.PhoneAction
import dev.foldcam.remote.ui.state.PhoneScreen
import dev.foldcam.remote.ui.state.PhoneSource
import dev.foldcam.remote.ui.state.PhoneUiState
import dev.foldcam.remote.ui.state.Session
import dev.foldcam.remote.ui.state.SessionPhase
import dev.foldcam.remote.ui.state.Step
import dev.foldcam.remote.ui.state.reduce
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Hal yang hanya bisa dilakukan Activity. */
interface PhoneEffects {
    fun grant(step: Step)

    fun startSession()

    fun endSession()
}

/** Status sesi hanya datang dari [SessionManager]; tombol hanya meminta. */
class RealPhoneSource(
    scope: CoroutineScope,
    session: StateFlow<SessionState>,
    foldable: Boolean,
) : PhoneSource {
    /** Activity yang sedang hidup; dikosongkan saat ia dihancurkan. */
    var effects: PhoneEffects? = null

    private val current =
        MutableStateFlow(
            PhoneUiState(
                PhoneScreen.Onboarding(Step.SCREEN_CAPTURE),
                foldable,
                session.value.toUi(),
                features = emptySet(),
            ),
        )
    override val state: StateFlow<PhoneUiState> = current

    init {
        scope.launch { session.collect { dispatch(PhoneAction.SessionChanged(it.toUi())) } }
    }

    override fun dispatch(action: PhoneAction) {
        when (action) {
            PhoneAction.GrantStep ->
                (current.value.screen as? PhoneScreen.Onboarding)?.let { effects?.grant(it.step) }
            PhoneAction.StartSession -> effects?.startSession()
            PhoneAction.EndSession -> effects?.endSession()
            is PhoneAction.PermissionsRead, is PhoneAction.SessionChanged -> current.update { reduce(it, action) }
            else -> Unit
        }
    }
}

private fun SessionState.toUi(): Session {
    val streaming = this as? SessionState.Streaming
    val phase =
        when (this) {
            SessionState.Idle -> SessionPhase.IDLE
            SessionState.Waiting -> SessionPhase.CONNECTING
            is SessionState.Streaming -> SessionPhase.STREAMING
        }
    return Session(phase, streaming?.transport, streaming?.fps, latencyMs = null, posture = null, watchName = "")
}
