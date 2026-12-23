package dev.wearcam.remote.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.BatteryManager
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.wearcam.remote.R
import dev.wearcam.remote.camera.CameraController
import dev.wearcam.remote.transport.CommandLedger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.concurrent.thread

/** Memegang berbagi layar dan server selama sesi. */
private const val TAG = "WearCam"

@AndroidEntryPoint
class SessionService : Service() {
    @Inject
    lateinit var manager: SessionManager

    @Inject
    lateinit var watches: WatchRegistry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var control: ControlServer? = null

    private var share: ScreenShare? = null
    private var links: PhoneLinks? = null
    private var rate: Thread? = null

    // Jam selalu memulai lewat Bluetooth, dan pendengar mati begitu Bluetooth dimatikan.
    private val bluetooth =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                    BluetoothAdapter.STATE_ON -> links?.restartBluetooth()
                    BluetoothAdapter.STATE_OFF ->
                        Toast.makeText(context, R.string.bluetooth_off, Toast.LENGTH_LONG).show()
                }
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when {
            intent?.action != ACTION_START -> stopSelf()
            share == null -> begin(intent)
        }
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent) {
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
        val projection =
            data?.let {
                getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra(EXTRA_RESULT, 0), it)
            }
        if (projection == null) {
            stopSelf()
            return
        }
        val screen = ScreenShare(this, projection, manager, ::stopSelf)
        share = screen
        manager.captureStarted()
        CameraController.keepScreenOn(true)
        val doors =
            PhoneLinks(this) { id ->
                watches.watch.value
                    ?.takeIf { it.id == id }
                    ?.key
            }
        val dropSilent = {
            Log.i(TAG, "jam diam 4,5 detik, preview diputus")
            screen.drop()
        }
        val camera = AccessibilityCameraPort()
        val server =
            ControlServer(
                PhoneReadings(doors::wifiHost, ::batteryPercent, camera::read),
                CommandLedger(),
                onDead = dropSilent,
                run = CameraCommands(camera)::run,
            )
        doors.start(screen::serve, server::serve)
        links = doors
        control = server
        follow(server, screen)
        ContextCompat.registerReceiver(
            this,
            bluetooth,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            // Lihat BluetoothFollower: aplikasi Bluetooth hanya didengar penerima EXPORTED.
            ContextCompat.RECEIVER_EXPORTED,
        )
        rate =
            thread(name = "wearcam-rate", isDaemon = true) {
                try {
                    while (true) {
                        Thread.sleep(RATE_MS)
                        manager.previewRate(screen.takeSentCount())
                    }
                } catch (_: InterruptedException) {
                    // Sesi selesai.
                }
            }
    }

    private fun follow(
        server: ControlServer,
        screen: ScreenShare,
    ) {
        // Jejak untuk uji di perangkat.
        scope.launch {
            manager.state
                .map { (it as? SessionState.Streaming)?.transport?.let { kind -> "preview $kind" } ?: it.toString() }
                .distinctUntilChanged()
                .collect { Log.i(TAG, it) }
        }
        // Yang dikirim ke jam hanya layar kamera, bukan aplikasi lain yang dibuka selama sesi.
        scope.launch {
            flow {
                while (true) {
                    emit(CameraController.inFront())
                    delay(GATE_MS)
                }
            }.openAfter(OPEN_AFTER_MS)
                .collect {
                    screen.cameraInFront(it)
                    manager.cameraInFront(it)
                    Log.i(TAG, if (it) "preview dikirim: kamera di depan" else "preview ditahan: kamera tidak di depan")
                }
        }
        // Jam dilupakan atau diganti: sambungan yang sedang jalan diputus.
        scope.launch {
            watches.watch.drop(1).collect {
                server.drop()
                screen.drop()
            }
        }
    }

    private fun batteryPercent(): Int =
        getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    override fun onDestroy() {
        if (links != null) unregisterReceiver(bluetooth)
        rate?.interrupt()
        scope.cancel()
        control?.bye()
        links?.close()
        share?.close()
        links = null
        share = null
        control = null
        CameraController.keepScreenOn(false)
        manager.captureStopped()
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.session_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val stop =
            PendingIntent.getService(
                this,
                0,
                Intent(this, SessionService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val open =
            PendingIntent.getActivity(
                this,
                0,
                checkNotNull(packageManager.getLaunchIntentForPackage(packageName)),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return Notification
            .Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(getString(R.string.session_sharing))
            .setContentText(getString(R.string.session_sharing_detail))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.end_session), stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "session"
        private const val NOTIFICATION_ID = 1
        private const val RATE_MS = 1_000L
        private const val GATE_MS = 100L
        private const val OPEN_AFTER_MS = 500L
        private const val ACTION_START = "dev.wearcam.remote.session.START"
        private const val ACTION_STOP = "dev.wearcam.remote.session.STOP"
        private const val EXTRA_RESULT = "result"
        private const val EXTRA_DATA = "data"

        fun start(
            context: Context,
            resultCode: Int,
            data: Intent,
        ) {
            context.startForegroundService(
                Intent(context, SessionService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_RESULT, resultCode)
                    .putExtra(EXTRA_DATA, data),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SessionService::class.java))
        }
    }
}
