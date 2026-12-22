package dev.foldcam.remote.spike

import dev.foldcam.remote.protocol.ControlMessage

/** Balasan untuk satu pesan kontrol; [press] mengembalikan alasan gagal, atau null bila berhasil. */
fun controlReply(
    message: ControlMessage,
    press: () -> String?,
): ControlMessage? =
    when (message) {
        is ControlMessage.Shutter -> {
            val failure = press()
            if (failure == null) ControlMessage.ShotOk(message.id) else ControlMessage.ShotFailed(message.id, failure)
        }
        is ControlMessage.Ping -> ControlMessage.Pong(message.sentAtMs)
        else -> null
    }
