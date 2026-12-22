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
        val watchId: String = "",
        val channel: Channel = Channel.CONTROL,
        val nonce: String = "",
    ) : ControlMessage

    @Serializable
    @SerialName("challenge")
    data class Challenge(
        val nonce: String,
        val proof: String,
    ) : ControlMessage

    @Serializable
    @SerialName("proof")
    data class Proof(
        val proof: String,
    ) : ControlMessage

    @Serializable
    @SerialName("rejected")
    data class Rejected(
        val reason: RejectReason,
    ) : ControlMessage

    /** HP mengakhiri sesi dengan sengaja. */
    @Serializable
    @SerialName("bye")
    data object Bye : ControlMessage

    @Serializable
    @SerialName("pair_request")
    data class PairRequest(
        val watchId: String,
        val watchName: String,
    ) : ControlMessage

    /** Hanya lewat kanal pairing Bluetooth, yang sudah dienkripsi oleh pemasangan perangkat. */
    @Serializable
    @SerialName("pair_offer")
    data class PairOffer(
        val code: String,
        val key: String,
        val phoneName: String,
    ) : ControlMessage

    @Serializable
    @SerialName("pair_confirm")
    data object PairConfirm : ControlMessage

    @Serializable
    @SerialName("pair_done")
    data object PairDone : ControlMessage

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
        /** Alamat Wi-Fi HP saat ini, untuk pindah balik dari Bluetooth. */
        val host: String? = null,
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

enum class Channel { CONTROL, VIDEO }

enum class RejectReason { UNPAIRED, VERSION }

/** Satu pesan JSON per baris. */
object ControlCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(message: ControlMessage): String = json.encodeToString(ControlMessage.serializer(), message)

    fun decode(line: String): ControlMessage? =
        try {
            json.decodeFromString(ControlMessage.serializer(), line)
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
