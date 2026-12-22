package dev.foldcam.remote.session

import dev.foldcam.remote.protocol.CameraMode
import dev.foldcam.remote.protocol.ControlMessage
import dev.foldcam.remote.protocol.FailureReason
import java.util.concurrent.TimeUnit

private const val MAX_MODE_PRESSES = 3

/** Kamera bawaan seperti yang dibutuhkan untuk menjalankan perintah. Semua panggilan memblokir. */
interface CameraPort {
    fun read(): ControlMessage.Camera

    fun shutter(): String?

    fun tapMode(target: CameraMode): String?

    fun tapLens(lens: String): String?

    /** Membuka panel zoom yang menyusut; null bila tekanan terkirim. */
    fun revealLenses(): String?

    /** Lensa yang diingat untuk [mode] ternyata tidak bisa dicapai. */
    fun forgetLenses(mode: CameraMode)

    val calibrating: Boolean
}

/** Menjalankan satu perintah dan menunggu sampai hasilnya terlihat di kamera. */
class CameraCommands(
    private val camera: CameraPort,
    private val confirmMs: Long = 2_500,
    private val pollMs: Long = 100,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    /** null bila selesai, selain itu satu [FailureReason] atau alasan tekanan yang gagal. */
    fun run(command: ControlMessage.Command): String? = if (camera.calibrating) FailureReason.CALIBRATING else press(camera.read(), command)

    private fun press(
        now: ControlMessage.Camera,
        command: ControlMessage.Command,
    ): String? =
        if (!now.open) {
            if (now.serviceOff) FailureReason.ACCESSIBILITY_OFF else FailureReason.CAMERA_NOT_FOREGROUND
        } else {
            when (command) {
                is ControlMessage.Shutter -> shoot(now)
                is ControlMessage.Record -> record(now, command.on)
                is ControlMessage.SetMode -> mode(now, command.mode)
                is ControlMessage.SetLens -> lens(now, command.lens)
            }
        }

    private fun shoot(now: ControlMessage.Camera) =
        if (now.mode == CameraMode.VIDEO || now.mode == CameraMode.OTHER) FailureReason.WRONG_MODE else camera.shutter()

    private fun record(
        now: ControlMessage.Camera,
        on: Boolean,
    ): String? =
        when {
            now.mode != CameraMode.VIDEO -> FailureReason.WRONG_MODE
            (now.recordingSeconds != null) == on -> null
            else -> camera.shutter() ?: Budget().await { (it.recordingSeconds != null) == on }.failure
        }

    private fun mode(
        now: ControlMessage.Camera,
        target: CameraMode,
    ): String? = if (now.recordingSeconds != null) FailureReason.WRONG_MODE else switch(now.mode, target, Budget(), MAX_MODE_PRESSES)

    /** Judul tujuan bisa tergeser keluar layar, jadi bisa perlu lebih dari satu tekanan. */
    private fun switch(
        current: CameraMode,
        target: CameraMode,
        budget: Budget,
        pressesLeft: Int,
    ): String? {
        if (current == target) return null
        val failed = if (pressesLeft == 0) FailureReason.NOT_CONFIRMED else camera.tapMode(target)
        // Di tengah pergantian akar mode bisa sebentar tidak dikenal; itu belum berubah.
        val seen = if (failed == null) budget.await { it.mode != current && it.mode != CameraMode.OTHER } else null
        return when {
            seen == null -> failed
            seen.failure != null -> seen.failure
            else -> switch(seen.camera.mode, target, budget, pressesLeft - 1)
        }
    }

    private fun lens(
        now: ControlMessage.Camera,
        lens: String,
    ): String? = if (now.lens == lens) null else choose(now.mode, lens, Budget())

    private fun choose(
        mode: CameraMode,
        lens: String,
        budget: Budget,
    ): String? {
        val first = camera.tapLens(lens)
        val failed = if (first == FailureReason.NOT_FOUND) revealed(lens, budget) else first
        return if (failed == FailureReason.NOT_FOUND) {
            camera.forgetLenses(mode)
            FailureReason.LENS_HIDDEN
        } else {
            failed ?: budget.await { it.lens == lens }.failure
        }
    }

    /** Membuka panel lalu menekan [lens] begitu chipnya muncul. */
    private fun revealed(
        lens: String,
        budget: Budget,
    ): String? {
        val failed = camera.revealLenses()
        return if (failed == null) budget.retry { camera.tapLens(lens) } else failed
    }

    private class Seen(
        val camera: ControlMessage.Camera,
        val failure: String?,
    )

    /** Waktu konfirmasi satu perintah, dipakai bersama oleh semua langkahnya. */
    private inner class Budget {
        private var polls = confirmMs / pollMs

        // Bacaan yang lambat tidak boleh memanjangkan batas melewati kesabaran jam.
        private val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(confirmMs)

        /** Mengulang [press] selama yang ditekan belum muncul di layar. */
        fun retry(press: () -> String?): String? {
            var result: String? = FailureReason.NOT_FOUND
            while (result == FailureReason.NOT_FOUND && pause()) result = press()
            return result
        }

        /** false bila waktunya habis. */
        private fun pause(): Boolean {
            val left = polls > 0 && System.nanoTime() < deadline
            if (left) {
                polls--
                sleep(pollMs)
            }
            return left
        }

        fun await(done: (ControlMessage.Camera) -> Boolean): Seen {
            var latest = ControlMessage.Camera(open = false)
            var confirmed = false
            while (!confirmed && pause()) {
                latest = camera.read()
                // Layar yang tidak terbaca tidak membuktikan apa pun, termasuk "tidak merekam": tunggu.
                confirmed = latest.open && done(latest)
            }
            val failure =
                when {
                    confirmed -> null
                    !latest.open -> FailureReason.CAMERA_NOT_FOREGROUND
                    else -> FailureReason.NOT_CONFIRMED
                }
            return Seen(latest, failure)
        }
    }
}
