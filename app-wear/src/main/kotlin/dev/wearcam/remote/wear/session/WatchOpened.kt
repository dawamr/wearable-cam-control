package dev.wearcam.remote.wear.session

import dev.wearcam.remote.transport.Opened
import dev.wearcam.remote.transport.PhoneId
import dev.wearcam.remote.transport.PhoneRegistry

/** Hasil satu kali membuka: sambungan, tawaran pairing, atau tidak ada HP terpasang. */
sealed interface WatchOpened {
    data class Link(
        val link: WatchLink,
        val phone: PhoneId,
    ) : WatchOpened

    /** [confirm] memblokir sampai HP setuju dan kunci tersimpan; keduanya menutup kanalnya. */
    data class Offer(
        val code: String,
        val confirm: () -> Unit,
        val cancel: () -> Unit,
        /** Jam sudah punya HP terpasang untuk dituju bila tawaran ini tidak jadi. */
        val hasPhone: Boolean = false,
    ) : WatchOpened

    data object NotPaired : WatchOpened
}

fun Opened.toWatch(registry: PhoneRegistry): WatchOpened =
    when (this) {
        is Opened.Connected -> WatchOpened.Link(AndroidWatchLink(link), phone)
        is Opened.Offer ->
            WatchOpened.Offer(
                offer.code,
                confirm = {
                    val key = client.confirm()
                    registry.save(PhoneId(address, offer.phoneName, registry.watchId(), key))
                    registry.setLast(address)
                    client.close()
                },
                cancel = client::close,
                hasPhone = registry.all().isNotEmpty(),
            )
        Opened.NotPaired -> WatchOpened.NotPaired
    }
