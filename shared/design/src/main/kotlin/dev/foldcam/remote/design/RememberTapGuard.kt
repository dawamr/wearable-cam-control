package dev.foldcam.remote.design

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * Membungkus aksi tap; hitungan dimulai ulang tiap kali [key] berubah.
 * [guardAppearance] dipakai bila kemunculan pertama pun hasil dari tap, misalnya lapisan "tap untuk batal".
 */
@Composable
fun rememberTapGuard(
    key: Any?,
    guardAppearance: Boolean = false,
): (action: () -> Unit) -> Unit {
    val first = remember { key }
    val revealedAt = remember(key) { if (key == first && !guardAppearance) 0L else SystemClock.elapsedRealtime() }
    return { action -> if (acceptsTap(revealedAt, SystemClock.elapsedRealtime())) action() }
}
