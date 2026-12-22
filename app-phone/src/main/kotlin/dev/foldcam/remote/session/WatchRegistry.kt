package dev.foldcam.remote.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.foldcam.remote.transport.PairedWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.Base64
import javax.inject.Singleton

private val ID = stringPreferencesKey("id")
private val NAME = stringPreferencesKey("name")
private val KEY = stringPreferencesKey("key")

private val Context.watchStore by preferencesDataStore(
    name = "paired_watch",
    // Berkas rusak: lebih baik pairing ulang daripada aplikasi tidak bisa dibuka.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Satu jam yang dipasangkan di HP; memasangkan yang baru menggantikan yang lama. */
interface WatchRegistry {
    val watch: StateFlow<PairedWatch?>

    fun save(watch: PairedWatch)

    fun forget()
}

/** Simpanan DataStore. [writes] harus menjalankan tulisan berurutan dan hidup selama aplikasi. */
class DataStoreWatchRegistry(
    private val store: DataStore<Preferences>,
    private val writes: CoroutineScope,
) : WatchRegistry {
    // Dibaca sambil memblokir: sebelum terbaca, server akan menjawab "belum dipasangkan"
    // dan jam lalu menghapus kuncinya.
    private val current = MutableStateFlow(runBlocking { decode(store.data.first()) })
    override val watch: StateFlow<PairedWatch?> = current

    override fun save(watch: PairedWatch) {
        current.value = watch
        writes.launch {
            store.edit {
                it[ID] = watch.id
                it[NAME] = watch.name
                it[KEY] = Base64.getEncoder().encodeToString(watch.key)
            }
        }
    }

    override fun forget() {
        current.value = null
        writes.launch { store.edit { it.clear() } }
    }

    private fun decode(prefs: Preferences): PairedWatch? {
        val id = prefs[ID]
        val name = prefs[NAME]
        val key = prefs[KEY]
        return if (id == null || name == null || key == null) null else PairedWatch(id, name, Base64.getDecoder().decode(key))
    }
}

@Module
@InstallIn(SingletonComponent::class)
object WatchRegistryModule {
    @Provides
    @Singleton
    fun watchRegistry(
        @ApplicationContext context: Context,
    ): WatchRegistry = DataStoreWatchRegistry(context.watchStore, CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)))
}
