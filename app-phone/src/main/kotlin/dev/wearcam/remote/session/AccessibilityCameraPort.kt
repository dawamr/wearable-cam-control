package dev.wearcam.remote.session

import dev.wearcam.remote.camera.CameraController
import dev.wearcam.remote.protocol.CameraMode
import kotlinx.coroutines.runBlocking

/** Dipanggil dari thread sambungan, tidak pernah dari main: pekerjaannya sendiri berjalan di main. */
class AccessibilityCameraPort : CameraPort {
    private val lenses = LensMemory()

    override fun read() = lenses.fill(runBlocking { CameraController.read() })

    override fun shutter() = runBlocking { CameraController.pressShutter() }

    override fun tapMode(target: CameraMode) = runBlocking { CameraController.pressMode(target) }

    override fun tapLens(lens: String) = runBlocking { CameraController.pressLens(lens) }

    override fun revealLenses() = runBlocking { CameraController.revealLenses() }

    override fun forgetLenses(mode: CameraMode) = lenses.forget(mode)

    override val calibrating get() = CameraController.calibrating
}
