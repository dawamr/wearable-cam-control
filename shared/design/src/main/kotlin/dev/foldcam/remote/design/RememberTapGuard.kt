package dev.foldcam.remote.design

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** Membungkus aksi tap; hitungan dimulai ulang tiap kali [key] berubah, kecuali saat pertama tampil. */
@Composable
fun rememberTapGuard(key: Any?): (action: () -> Unit) -> Unit {
    val first = remember { key }
    val revealedAt = remember(key) { if (key == first) 0L else SystemClock.elapsedRealtime() }
    return { action -> if (acceptsTap(revealedAt, SystemClock.elapsedRealtime())) action() }
}
