package dev.wearcam.remote.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.wearcam.remote.transport.PairedWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WatchRegistryTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Satu umur aplikasi: buka simpanan, jalankan [block], tunggu tulisannya, tutup. */
    private fun <T> launchApp(
        file: File,
        block: (WatchRegistry) -> T,
    ): T {
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
        val store = PreferenceDataStoreFactory.create(scope = storeScope) { file }
        val result = block(DataStoreWatchRegistry(store, writes))
        runBlocking {
            writes.coroutineContext.job.children
                .toList()
                .joinAll()
            storeScope.coroutineContext.job.cancelAndJoin()
        }
        return result
    }

    @Test(timeout = 10_000)
    fun registryRoundTripsTheWatch() {
        val file = File(folder.root, "watch.preferences_pb")
        launchApp(file) { it.save(PairedWatch("w1", "Galaxy Watch7", ByteArray(32) { 9 })) }

        // Terbaca langsung: server tidak boleh sempat menjawab "belum dipasangkan".
        val stored = launchApp(file) { it.watch.value }

        assertEquals("w1" to "Galaxy Watch7", stored?.id to stored?.name)
        assertArrayEquals(ByteArray(32) { 9 }, stored?.key)
    }

    @Test(timeout = 10_000)
    fun theLastChangeWins() {
        val file = File(folder.root, "watch.preferences_pb")
        launchApp(file) {
            it.save(PairedWatch("w1", "Old", ByteArray(32)))
            it.save(PairedWatch("w2", "New", ByteArray(32)))
        }
        assertEquals("w2", launchApp(file) { it.watch.value?.id })

        launchApp(file) { it.forget() }

        assertNull(launchApp(file) { it.watch.value })
    }
}
