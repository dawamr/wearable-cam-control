package dev.foldcam.remote.session

import dev.foldcam.remote.camera.CameraController
import dev.foldcam.remote.protocol.CameraMode
import kotlinx.coroutines.runBlocking

/** Dipanggil dari thread sambungan, tidak pernah dari main: pekerjaannya sendiri berjalan di main. */
class AccessibilityCameraPort : CameraPort {
    override fun read() = runBlocking { CameraController.read() }

    override fun shutter() = runBlocking { CameraController.pressShutter() }

    override fun tapMode(target: CameraMode) = runBlocking { CameraController.pressMode(target) }

    override fun tapLens(lens: String) = runBlocking { CameraController.pressLens(lens) }

    override val calibrating get() = CameraController.calibrating
}
