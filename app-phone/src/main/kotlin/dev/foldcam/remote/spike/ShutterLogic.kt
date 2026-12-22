package dev.foldcam.remote.spike

import dev.foldcam.remote.protocol.ControlMessage

/** Harus sama dengan android:packageNames di res/xml/shutter_service.xml. */
val CAMERA_PACKAGES = setOf("com.oplus.camera", "com.oppo.camera", "com.flyme.bxcamera")

private val SHUTTER_IDS = setOf("shutter_button", "shutter")
private val SHUTTER_LABELS = setOf("shutter", "capture", "take photo", "ambil foto", "jepret", "rana")

fun isCameraForeground(activePackage: CharSequence?): Boolean = activePackage?.toString() in CAMERA_PACKAGES

fun isShutterNode(
    viewId: String?,
    text: CharSequence?,
    description: CharSequence?,
): Boolean =
    viewId?.substringAfterLast('/') in SHUTTER_IDS ||
        listOf(text, description).any { it?.toString()?.trim()?.lowercase() in SHUTTER_LABELS }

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
