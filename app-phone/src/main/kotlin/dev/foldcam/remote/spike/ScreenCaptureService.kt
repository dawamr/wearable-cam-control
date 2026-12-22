package dev.foldcam.remote.spike

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import androidx.compose.runtime.mutableStateOf
import dev.foldcam.remote.BuildConfig
import dev.foldcam.remote.protocol.ControlCodec
import dev.foldcam.remote.protocol.Endpoints
import dev.foldcam.remote.protocol.FrameCodec
import dev.foldcam.remote.protocol.VideoProfile
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Memegang MediaProjection selama sesi; satu sink video aktif pada satu waktu. */
class ScreenCaptureService : Service() {
    private class Pipeline(
        val encoder: AvcEncoder,
        val cropper: GlCropper,
        val out: OutputStream,
        val onClosed: () -> Unit,
    ) {
        lateinit var sender: Thread
        val written = AtomicInteger()
    }

    private val lock = Any()
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var pipeline: Pipeline? = null
    private var width = 0
    private var height = 0
    private var densityDpi = 0
    private var tcpSocket: ServerSocket? = null
    private var tcpServer: LinkServer? = null
    private val bluetoothServers = mutableListOf<Closeable>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action != ACTION_START) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY

        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val data = intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startCapture(intent.getIntExtra(EXTRA_RESULT, 0), data)
        return START_NOT_STICKY
    }

    /** Menggantikan sink lama. [onClosed] dipanggil tepat sekali saat sink ini dilepas. */
    fun attachSink(
        profile: VideoProfile,
        out: OutputStream,
        onClosed: () -> Unit,
    ) {
        synchronized(lock) {
            val display = virtualDisplay
            if (display == null) {
                onClosed()
                return
            }
            detachLocked()

            lateinit var encoder: AvcEncoder
            val queue = SendQueue { encoder.requestKeyframe() }
            encoder = AvcEncoder(profile, queue)
            val cropper =
                GlCropper(encoder.inputSurface, profile.side, width, height, FramePacer(profile.fps)) { queue.isBackedUp }
            val next = Pipeline(encoder, cropper, out, onClosed)
            next.sender = thread(name = "foldcam-sender", start = false) { send(queue, next) }
            pipeline = next
            next.sender.start()
            logPipeline(next, queue)
            display.surface = cropper.surface
            Log.i(TAG, "Sink terpasang: $profile, layar ${width}x$height")
        }
    }

    /** Diagnostik M0: satu baris per detik selama sink ini aktif, untuk melihat di mana frame berhenti. */
    private fun logPipeline(
        target: Pipeline,
        queue: SendQueue,
    ) = thread(name = "foldcam-stats", isDaemon = true) {
        while (synchronized(lock) { pipeline === target }) {
            Thread.sleep(1_000)
            val cropper = target.cropper
            Log.i(
                TAG,
                "pipa layar=${cropper.received.getAndSet(0)} gambar=${cropper.drawn.getAndSet(0)} " +
                    "tertahan=${cropper.skippedBackedUp.getAndSet(0)} encode=${queue.offered.getAndSet(0)} " +
                    "dibuang=${queue.rejected.getAndSet(0)} kirim=${target.written.getAndSet(0)}",
            )
        }
    }

    private fun send(
        queue: SendQueue,
        target: Pipeline,
    ) {
        try {
            while (!Thread.currentThread().isInterrupted) {
                val frame = queue.take()
                FrameCodec.write(target.out, frame.header, frame.data)
                target.written.incrementAndGet()
                queue.recycle(frame)
            }
        } catch (_: InterruptedException) {
            // Sink dilepas.
        } catch (e: IOException) {
            Log.i(TAG, "Sink terputus: ${e.message}")
            synchronized(lock) { if (pipeline === target) detachLocked() }
        }
    }

    private fun detachLocked() {
        val old = pipeline ?: return
        pipeline = null
        virtualDisplay?.surface = null
        // Menutup stream membebaskan thread pengirim yang tertahan di write().
        runCatching { old.out.close() }
        stopSender(old.sender)
        old.cropper.release()
        old.encoder.release()
        old.onClosed()
    }

    private fun startCapture(
        resultCode: Int,
        data: Intent,
    ) {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val active = manager.getMediaProjection(resultCode, data)
        if (active == null) {
            stopSelf()
            return
        }
        readDisplaySize()
        active.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.i(TAG, "Screen projection dihentikan sistem")
                    stopSelf()
                }

                override fun onCapturedContentResize(
                    newWidth: Int,
                    newHeight: Int,
                ) = resize(newWidth, newHeight)
            },
            Handler(Looper.getMainLooper()),
        )
        projection = active
        virtualDisplay =
            active.createVirtualDisplay(
                "foldcam",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                null,
                null,
                null,
            )
        current = this
        running.value = true
        startVideoServer()
        startControlServer()
        listenBluetooth("FoldCam-video", Endpoints.VIDEO_UUID) { serveVideo(VideoProfile.BLUETOOTH, it) }
    }

    private fun startVideoServer() {
        val socket =
            try {
                ServerSocket(Endpoints.VIDEO_TCP_PORT)
            } catch (e: IOException) {
                Log.e(TAG, "Port video tidak bisa dibuka", e)
                return
            }
        tcpSocket = socket
        tcpServer =
            LinkServer({ acceptTcp(socket) }, BuildConfig.SPIKE_TOKEN) { serveVideo(VideoProfile.WIFI, it) }
                .also { it.start() }
    }

    private fun acceptTcp(server: ServerSocket): Connection {
        val client = server.accept()
        client.tcpNoDelay = true
        client.sendBufferSize = SEND_BUFFER
        // Hanya membatasi pembacaan hello; setelah itu server video tidak membaca lagi.
        client.soTimeout = HELLO_TIMEOUT_MS
        return Connection(client.getInputStream(), client.getOutputStream()) { client.close() }
    }

    private fun serveVideo(
        profile: VideoProfile,
        connection: Connection,
    ) {
        val closed = CountDownLatch(1)
        attachSink(profile, BufferedOutputStream(connection.output, SEND_BUFFER)) { closed.countDown() }
        closed.await()
    }

    /** RFCOMM butuh izin Bluetooth; tanpa itu preview tetap jalan, hanya kontrol yang mati. */
    private fun listenBluetooth(
        name: String,
        uuid: UUID,
        serve: (Connection) -> Unit,
    ) {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Izin Bluetooth belum diberikan, $name tidak dibuka")
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        val socket =
            try {
                adapter.listenUsingRfcommWithServiceRecord(name, uuid)
            } catch (e: IOException) {
                Log.e(TAG, "Bluetooth $name tidak bisa dibuka", e)
                return
            }
        val accept = {
            val client = socket.accept()
            Connection(client.inputStream, client.outputStream) { client.close() }
        }
        val server = LinkServer(accept, BuildConfig.SPIKE_TOKEN, serve).also { it.start() }
        bluetoothServers +=
            Closeable {
                server.stop()
                socket.close()
            }
    }

    private fun startControlServer() = listenBluetooth("FoldCam-control", Endpoints.CONTROL_UUID, ::serveControl)

    private fun serveControl(connection: Connection) {
        while (true) {
            val line = ControlCodec.readLine(connection.input) ?: return
            val message = ControlCodec.decode(line) ?: continue
            val reply = controlReply(message, ::pressShutter) ?: continue
            connection.output.write((ControlCodec.encode(reply) + "\n").toByteArray())
            connection.output.flush()
        }
    }

    private fun pressShutter(): String? {
        val service = ShutterService.current ?: return "accessibility_off"
        val results = LinkedBlockingQueue<List<String?>>()
        service.press { results.offer(listOf(it)) }
        val result = results.poll(PRESS_TIMEOUT_MS, TimeUnit.MILLISECONDS) ?: return "timeout"
        return result.first()
    }

    @Suppress("DEPRECATION")
    private fun readDisplaySize() {
        val metrics = DisplayMetrics()
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        width = metrics.widthPixels
        height = metrics.heightPixels
        densityDpi = metrics.densityDpi
    }

    private fun resize(
        newWidth: Int,
        newHeight: Int,
    ) {
        synchronized(lock) {
            if (newWidth == width && newHeight == height) return
            Log.i(TAG, "Layar berubah ${width}x$height -> ${newWidth}x$newHeight")
            width = newWidth
            height = newHeight
            virtualDisplay?.resize(width, height, densityDpi)
            pipeline?.cropper?.resize(width, height)
        }
    }

    override fun onDestroy() {
        current = null
        running.value = false
        tcpServer?.stop()
        runCatching { tcpSocket?.close() }
        bluetoothServers.forEach { runCatching { it.close() } }
        bluetoothServers.clear()
        synchronized(lock) {
            detachLocked()
            virtualDisplay?.release()
            virtualDisplay = null
        }
        projection?.stop()
        projection = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Sesi FoldCam", NotificationManager.IMPORTANCE_LOW),
        )
        val stop =
            PendingIntent.getService(
                this,
                0,
                Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return Notification
            .Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("FoldCam sedang membagikan layar")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    companion object {
        private const val TAG = "FoldCamSpike"
        private const val CHANNEL = "session"
        private const val NOTIFICATION_ID = 1
        private const val SEND_BUFFER = 65_536
        private const val HELLO_TIMEOUT_MS = 5_000
        private const val PRESS_TIMEOUT_MS = 3_000L
        private const val ACTION_START = "dev.foldcam.remote.START"
        private const val ACTION_STOP = "dev.foldcam.remote.STOP"
        private const val EXTRA_RESULT = "result"
        private const val EXTRA_DATA = "data"

        @Volatile
        var current: ScreenCaptureService? = null
            private set

        val running = mutableStateOf(false)

        fun start(
            context: Context,
            resultCode: Int,
            data: Intent,
        ) {
            context.startForegroundService(
                Intent(context, ScreenCaptureService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_RESULT, resultCode)
                    .putExtra(EXTRA_DATA, data),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
        }
    }
}
