package dev.foldcam.remote.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.concurrent.thread

class StopSenderTest {
    // Sink dilepas oleh thread pengirim sendiri saat socket putus; pelepasan itu masih harus join thread GL.
    @Test
    fun senderStoppingItselfCanStillJoinOtherThreads() {
        var failure: Throwable? = null
        val sender =
            thread(start = false) {
                failure =
                    runCatching {
                        stopSender(Thread.currentThread())
                        thread { Thread.sleep(50) }.join()
                    }.exceptionOrNull()
            }
        sender.start()
        sender.join(2_000)

        assertNull(failure)
    }

    @Test
    fun stoppingFromOutsideWakesABlockedSender() {
        val sender = thread { runCatching { Thread.sleep(10_000) } }

        stopSender(sender)
        sender.join(2_000)

        assertFalse(sender.isAlive)
    }
}
