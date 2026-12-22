package dev.foldcam.remote.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.foldcam.remote.camera.CameraController
import dev.foldcam.remote.camera.ShutterPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Singleton

private val X = floatPreferencesKey("x")
private val Y = floatPreferencesKey("y")
private val WIDTH = intPreferencesKey("width")
private val HEIGHT = intPreferencesKey("height")

/** Berkas rusak berarti belum dikalibrasi, bukan aplikasi yang tidak bisa dibuka. */
internal val calibrationCorruption = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }

private val Context.calibrationStore by preferencesDataStore(name = "shutter_point", corruptionHandler = calibrationCorruption)

/** Titik shutter hasil kalibrasi; tiap perubahan langsung dipakai penekan tombol. */
interface CalibrationStore {
    val point: StateFlow<ShutterPoint?>

    fun save(point: ShutterPoint)

    fun clear()
}

/** Simpanan DataStore. [writes] harus menjalankan tulisan berurutan dan hidup selama aplikasi. */
class DataStoreCalibrationStore(
    private val store: DataStore<Preferences>,
    private val writes: CoroutineScope,
) : CalibrationStore {
    // Dibaca sambil memblokir supaya titiknya sudah terpasang sebelum tekanan pertama.
    private val current = MutableStateFlow(runBlocking { decode(store.data.first()) })
    override val point: StateFlow<ShutterPoint?> = current

    init {
        CameraController.shutterPoint = current.value
    }

    override fun save(point: ShutterPoint) {
        use(point)
        writes.launch {
            store.edit {
                it[X] = point.x
                it[Y] = point.y
                it[WIDTH] = point.windowWidth
                it[HEIGHT] = point.windowHeight
            }
        }
    }

    override fun clear() {
        use(null)
        writes.launch { store.edit { it.clear() } }
    }

    private fun use(point: ShutterPoint?) {
        current.value = point
        CameraController.shutterPoint = point
    }

    private fun decode(prefs: Preferences): ShutterPoint? {
        val x = prefs[X]
        val y = prefs[Y]
        val width = prefs[WIDTH]
        val height = prefs[HEIGHT]
        return if (x == null || y == null || width == null || height == null) null else ShutterPoint(x, y, width, height)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object CalibrationStoreModule {
    @Provides
    @Singleton
    fun calibrationStore(
        @ApplicationContext context: Context,
    ): CalibrationStore =
        DataStoreCalibrationStore(context.calibrationStore, CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)))
}
