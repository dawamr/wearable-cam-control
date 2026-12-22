package dev.foldcam.remote.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.foldcam.remote.camera.CameraController
import dev.foldcam.remote.camera.ShutterPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CalibrationStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val point = ShutterPoint(0.5f, 0.9f, 1368, 3192)

    /** Satu umur aplikasi: buka simpanan, jalankan [block], tunggu tulisannya, tutup. */
    private fun <T> launchApp(
        file: File,
        block: (CalibrationStore) -> T,
    ): T {
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
        val store = PreferenceDataStoreFactory.create(calibrationCorruption, scope = storeScope) { file }
        val result = block(DataStoreCalibrationStore(store, writes))
        runBlocking {
            writes.coroutineContext.job.children
                .toList()
                .joinAll()
            storeScope.coroutineContext.job.cancelAndJoin()
        }
        return result
    }

    @Test(timeout = 10_000)
    fun theSavedPointIsUsedFromTheFirstPress() {
        val file = File(folder.root, "shutter.preferences_pb")
        launchApp(file) { it.save(point) }
        CameraController.shutterPoint = null

        // Terpasang di pengendali begitu simpanan dibuat, sebelum layar apa pun.
        val stored = launchApp(file) { CameraController.shutterPoint }

        assertEquals(point, stored)
    }

    @Test(timeout = 10_000)
    fun clearingGoesBackToAutomatic() {
        val file = File(folder.root, "shutter.preferences_pb")
        launchApp(file) { it.save(point) }

        launchApp(file) { it.clear() }

        assertNull(launchApp(file) { it.point.value })
        assertNull(CameraController.shutterPoint)
    }

    @Test(timeout = 10_000)
    fun aCorruptFileMeansNotCalibrated() {
        val file = File(folder.root, "shutter.preferences_pb").apply { writeText("bukan protobuf") }

        assertNull(launchApp(file) { it.point.value })
    }
}
