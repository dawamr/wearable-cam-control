package dev.foldcam.remote.camera

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class HandOffTest {
    @Test
    fun theResultOfQueuedWorkComesBack() {
        val result = runBlocking { handOff<String>(1_000, { thread(block = it) }) { _, done -> done("ok") } }

        assertEquals("ok", result)
    }

    @Test
    fun workStillQueuedWhenTheCallerGivesUpNeverRuns() {
        val queue = mutableListOf<() -> Unit>()
        var pressed = false

        val result = runBlocking { handOff<String>(20, queue::add) { _, _ -> pressed = true } }
        queue.forEach { it() }

        assertNull(result)
        assertFalse(pressed)
    }

    @Test
    fun slowWorkSeesThatItIsNoLongerWanted() {
        val wantedLater = AtomicReference<Boolean>()
        val finished = CountDownLatch(1)

        runBlocking {
            handOff<String>(20, { thread(block = it) }) { wanted, _ ->
                Thread.sleep(200)
                wantedLater.set(wanted())
                finished.countDown()
            }
        }

        finished.await(2, TimeUnit.SECONDS)
        assertEquals(false, wantedLater.get())
    }
}
