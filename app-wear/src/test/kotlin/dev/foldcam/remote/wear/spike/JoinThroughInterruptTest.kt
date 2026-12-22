package dev.foldcam.remote.wear.spike

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class JoinThroughInterruptTest {
    @Test
    fun waitsForTheWorkerEvenWhenTheCallerWasInterrupted() {
        val worker = thread { Thread.sleep(100) }
        Thread.currentThread().interrupt()

        joinThroughInterrupt(worker)

        assertFalse(worker.isAlive)
        assertTrue("status interrupt harus dipertahankan", Thread.interrupted())
    }
}
