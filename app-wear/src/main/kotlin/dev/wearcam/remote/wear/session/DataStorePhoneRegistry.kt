package dev.wearcam.remote.wear.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.wearcam.remote.transport.PhoneId
import dev.wearcam.remote.transport.PhoneRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.util.Base64
import java.util.UUID

private const val KEY_PREFIX = "key:"
private val WATCH_ID = stringPreferencesKey("watchId")
private val LAST = stringPreferencesKey("last")

private val Context.phoneStore by preferencesDataStore(
    name = "phones",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

private fun nameKey(address: String) = stringPreferencesKey("name:$address")

private fun secretKey(address: String) = stringPreferencesKey(KEY_PREFIX + address)

/** HP terpasang di DataStore, satu kunci per alamat. Semua fungsi memblokir: panggil di luar thread utama. */
class DataStorePhoneRegistry(
    private val store: DataStore<Preferences>,
) : PhoneRegistry {
    constructor(context: Context) : this(context.phoneStore)

    private fun read() = runBlocking { store.data.first() }

    private fun write(change: (MutablePreferences) -> Unit) = runBlocking { store.edit(change) }

    override fun watchId(): String =
        read()[WATCH_ID] ?: write { prefs ->
            if (prefs[WATCH_ID] == null) prefs[WATCH_ID] = UUID.randomUUID().toString()
        }[WATCH_ID]!!

    override fun all(): List<PhoneId> {
        val id = watchId()
        val prefs = read()
        return prefs.asMap().keys.filter { it.name.startsWith(KEY_PREFIX) }.map { entry ->
            val address = entry.name.removePrefix(KEY_PREFIX)
            val key = Base64.getDecoder().decode(prefs[secretKey(address)])
            PhoneId(address, prefs[nameKey(address)].orEmpty(), id, key)
        }
    }

    override fun save(phone: PhoneId) {
        write {
            it[nameKey(phone.address)] = phone.name
            it[secretKey(phone.address)] = Base64.getEncoder().encodeToString(phone.key)
        }
    }

    override fun forget(address: String) {
        write {
            it.remove(nameKey(address))
            it.remove(secretKey(address))
        }
    }

    override fun lastAddress(): String? = read()[LAST]

    override fun setLast(address: String) {
        write { it[LAST] = address }
    }
}
