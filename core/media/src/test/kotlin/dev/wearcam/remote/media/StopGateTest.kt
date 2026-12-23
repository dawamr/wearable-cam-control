package dev.wearcam.remote.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class StopGateTest {
    @Test
    fun workArrivingAfterStopDoesNotRun() {
        val gate = StopGate()
        var ran = false

        gate.stop {}
        gate.whileRunning { ran = true }

        assertFalse(ran)
    }

    // Di perangkat: codec.stop() berjalan selagi callback encoder memegang buffer, lalu callback melempar.
    @Test
    fun stopWaitsForTheWorkAlreadyRunning() {
        val gate = StopGate()
        val order = CopyOnWriteArrayList<String>()
        val started = CountDownLatch(1)
        val callback =
            thread {
                gate.whileRunning {
                    started.countDown()
                    Thread.sleep(100)
                    order += "callback done"
                }
            }

        started.await()
        gate.stop { order += "stopped" }
        callback.join()

        assertEquals(listOf("callback done", "stopped"), order)
    }
}
