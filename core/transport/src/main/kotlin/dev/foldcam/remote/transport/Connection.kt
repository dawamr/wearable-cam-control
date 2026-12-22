package dev.foldcam.remote.transport

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream

class Connection(
    val input: InputStream,
    val output: OutputStream,
    private val closer: () -> Unit,
) : Closeable {
    override fun close() {
        runCatching { closer() }
    }
}
