package dev.foldcam.remote.wear.spike

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class FirstReachableTest {
    @Test
    fun skipsAPairedPhoneThatDoesNotAnswer() {
        val result = firstReachable(listOf("lama", "baru")) { if (it == "lama") throw IOException("mati") else it }
        assertEquals("baru", result)
    }

    @Test
    fun reportsTheLastFailureWhenNoneAnswers() {
        val error = assertThrows(IOException::class.java) { firstReachable(listOf("a", "b")) { throw IOException(it) } }
        assertEquals("b", error.message)
    }

    @Test
    fun noPairedPhoneIsAnError() {
        assertThrows(IOException::class.java) { firstReachable(emptyList<String>()) { it } }
    }
}
