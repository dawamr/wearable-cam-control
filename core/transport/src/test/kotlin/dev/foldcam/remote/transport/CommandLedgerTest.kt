package dev.foldcam.remote.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandLedgerTest {
    @Test
    fun aCommandIdRunsOnlyOnce() {
        val ledger = CommandLedger()
        var runs = 0

        assertNull(ledger.runOnce("a") { runs++.let { null } })
        assertNull(ledger.runOnce("a") { runs++.let { "kedua" } })
        assertEquals("gagal", ledger.runOnce("b") { runs++.let { "gagal" } })
        assertEquals("gagal", ledger.runOnce("b") { runs++.let { null } })
        assertEquals(2, runs)
    }
}
