package dev.foldcam.remote.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

@Serializable
sealed interface ControlMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(
        val protocolVersion: Int,
        val token: String,
    ) : ControlMessage

    /** Balasan HP untuk hello di kanal kontrol; [host] adalah alamat Wi-Fi HP, null bila tidak ada. */
    @Serializable
    @SerialName("welcome")
    data class Welcome(
        val host: String?,
    ) : ControlMessage

    @Serializable
    @SerialName("status")
    data class Status(
        val batteryPercent: Int,
    ) : ControlMessage

    @Serializable
    @SerialName("shutter")
    data class Shutter(
        val id: String,
    ) : ControlMessage

    @Serializable
    @SerialName("shot_ok")
    data class ShotOk(
        val id: String,
    ) : ControlMessage

    @Serializable
    @SerialName("shot_failed")
    data class ShotFailed(
        val id: String,
        val reason: String,
    ) : ControlMessage

    @Serializable
    @SerialName("ping")
    data class Ping(
        val sentAtMs: Long,
    ) : ControlMessage

    @Serializable
    @SerialName("pong")
    data class Pong(
        val sentAtMs: Long,
    ) : ControlMessage
}

/** Satu pesan JSON per baris. */
object ControlCodec {
    fun encode(message: ControlMessage): String = Json.encodeToString(ControlMessage.serializer(), message)

    fun decode(line: String): ControlMessage? =
        try {
            Json.decodeFromString(ControlMessage.serializer(), line)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    /** Membaca per byte supaya frame biner setelah '\n' tidak ikut termakan. */
    fun readLine(
        input: InputStream,
        maxBytes: Int = 4096,
    ): String? {
        val line = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            if (byte < 0) return null
            if (byte == '\n'.code) return line.toString(Charsets.UTF_8.name())
            if (line.size() >= maxBytes) throw IOException("Baris kontrol lebih dari $maxBytes byte")
            line.write(byte)
        }
    }
}

fun isValidHello(
    message: ControlMessage?,
    expectedToken: String,
): Boolean =
    expectedToken.isNotEmpty() &&
        message is ControlMessage.Hello &&
        message.protocolVersion == PROTOCOL_VERSION &&
        message.token == expectedToken
