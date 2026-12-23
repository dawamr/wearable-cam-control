package dev.wearcam.remote.wear.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.wearcam.remote.transport.PhoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStorePhoneRegistryTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Satu umur aplikasi. */
    private fun <T> launchApp(block: (DataStorePhoneRegistry) -> T): T {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "phones.preferences_pb") }
        val result = block(DataStorePhoneRegistry(store))
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        return result
    }

    private fun phone(
        address: String,
        name: String,
        key: Int,
    ) = PhoneId(address, name, "", ByteArray(32) { key.toByte() })

    @Test(timeout = 10_000)
    fun watchIdIsMadeOnceAndGivenToEveryPhone() {
        val id =
            launchApp {
                it.save(phone("AA", "Meizu", 1))
                it.watchId()
            }

        assertEquals(32, id.replace("-", "").length)
        launchApp {
            assertEquals(id, it.watchId())
            assertEquals(id, it.all().single().watchId)
        }
    }

    @Test(timeout = 10_000)
    fun keepsTwoPhonesAndTheLastUsed() {
        launchApp {
            it.save(phone("AA", "Meizu", 1))
            it.save(phone("BB", "Oppo", 2))
            it.setLast("BB")
        }

        launchApp {
            val phones = it.all().associateBy(PhoneId::address)
            assertEquals(setOf("AA", "BB"), phones.keys)
            assertEquals("Oppo", phones.getValue("BB").name)
            assertArrayEquals(ByteArray(32) { 2 }, phones.getValue("BB").key)
            assertEquals("BB", it.lastAddress())
        }
    }

    @Test(timeout = 10_000)
    fun forgettingAPhoneKeepsTheOther() {
        launchApp {
            assertNull(it.lastAddress())
            it.save(phone("AA", "Meizu", 1))
            it.save(phone("BB", "Oppo", 2))
            it.forget("AA")
        }

        launchApp { assertEquals(listOf("BB"), it.all().map(PhoneId::address)) }
    }
}
