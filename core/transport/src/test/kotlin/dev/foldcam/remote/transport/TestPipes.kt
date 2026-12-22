package dev.foldcam.remote.transport

import java.io.PipedInputStream
import java.io.PipedOutputStream

/** Dua ujung sambungan di memori: (jam, HP). */
internal fun pipedPair(): Pair<Connection, Connection> {
    val toPhone = PipedOutputStream()
    val toWatch = PipedOutputStream()
    val phone = Connection(PipedInputStream(toPhone, 8192), toWatch) { toWatch.close() }
    val watch = Connection(PipedInputStream(toWatch, 8192), toPhone) { toPhone.close() }
    return watch to phone
}
