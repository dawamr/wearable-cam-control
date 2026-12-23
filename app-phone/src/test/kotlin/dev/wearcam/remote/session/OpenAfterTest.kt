package dev.wearcam.remote.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Gerbang menutup seketika, tetapi membuka hanya sesudah kamera bertahan di depan. */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenAfterTest {
    /** Pasangan (ms sesudah nilai sebelumnya, kamera di depan) menjadi (waktu, gerbang terbuka). */
    private fun gate(vararg seen: Pair<Long, Boolean>): List<Pair<Long, Boolean>> {
        val out = mutableListOf<Pair<Long, Boolean>>()
        runTest {
            flow {
                for ((after, inFront) in seen) {
                    delay(after)
                    emit(inFront)
                }
                delay(10_000)
            }.openAfter(500).collect { out += currentTime to it }
        }
        return out
    }

    @Test
    fun opensLateAndClosesAtOnce() {
        assertEquals(
            listOf(0L to false, 600L to true, 1_100L to false),
            gate(0L to false, 100L to true, 1_000L to false),
        )
    }

    /** Animasi yang lewat sebentar di atas kamera tidak membuka gerbang. */
    @Test
    fun aShortLookAtTheCameraOpensNothing() {
        assertEquals(listOf(0L to false), gate(0L to false, 100L to true, 300L to false))
    }

    @Test
    fun repeatedSightingsDoNotPostponeOpening() {
        assertEquals(
            listOf(500L to true),
            gate(0L to true, 100L to true, 100L to true, 100L to true, 100L to true, 100L to true),
        )
    }
}
