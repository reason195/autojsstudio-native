package autojs6.mobile.studio.native.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Foreground MediaProjection service. Each capture consent token is used for a
 * single virtual display; capture frames are converted off the main thread and
 * the projection is released when the user or system stops it.
 */
class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var displayWidth = 0
    private var displayHeight = 0
    private val captureMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundCompat()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_DATA) as? Intent
                }
                if (data == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startProjection(resultCode, data)
            }

            ACTION_STOP -> {
                releaseProjection()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        CaptureBridge.detach(this)
        releaseProjection()
        super.onDestroy()
    }

    suspend fun capture(): Bitmap? = withContext(Dispatchers.IO) {
        captureMutex.withLock {
            if (projection == null) return@withLock null
            ensureDisplay()

            val deadline = SystemClock.elapsedRealtime() + 2_200
            var recreated = false
            while (SystemClock.elapsedRealtime() < deadline) {
                val reader = imageReader
                if (reader != null) {
                    val image = runCatching { reader.acquireLatestImage() }.getOrNull()
                    if (image != null) {
                        return@withLock try {
                            imageToBitmap(image, displayWidth, displayHeight)
                        } finally {
                            image.close()
                        }
                    }
                }
                if (!recreated && SystemClock.elapsedRealtime() > deadline - 1_200) {
                    createDisplay()
                    recreated = true
                }
                delay(50)
            }
            null
        }
    }

    private fun startForegroundCompat() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        if (projection != null) return
        val manager = getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
        if (mediaProjection == null) {
            stopSelf()
            return
        }
        mediaProjection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    releaseProjection()
                    stopSelf()
                }
            },
            Handler(Looper.getMainLooper()),
        )
        projection = mediaProjection
        createDisplay()
        CaptureBridge.attach(this)
    }

    private fun ensureDisplay() {
        if (virtualDisplay == null || imageReader == null) createDisplay()
    }

    private fun createDisplay() {
        val activeProjection = projection ?: return
        runCatching {
            virtualDisplay?.release()
            virtualDisplay = null
            imageReader?.close()
            imageReader = null

            val metrics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
                bounds.width() to bounds.height()
            } else {
                val dm = resources.displayMetrics
                dm.widthPixels to dm.heightPixels
            }
            displayWidth = metrics.first.coerceAtLeast(1)
            displayHeight = metrics.second.coerceAtLeast(1)
            val density = resources.configuration.densityDpi

            val reader = ImageReader.newInstance(
                displayWidth,
                displayHeight,
                PixelFormat.RGBA_8888,
                2,
            )
            imageReader = reader
            virtualDisplay = activeProjection.createVirtualDisplay(
                "autojsstudio-capture",
                displayWidth,
                displayHeight,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                null,
            )
        }.onFailure {
            releaseProjection()
            stopSelf()
        }
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        buffer.rewind()
        val pixelStride = plane.pixelStride.coerceAtLeast(1)
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride

        if (width <= 0 || height <= 0 || rowStride < pixelStride * width) return null
        val padded = runCatching {
            Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null
        return try {
            padded.copyPixelsFromBuffer(buffer)
            if (paddedWidth == width) {
                padded
            } else {
                Bitmap.createBitmap(padded, 0, 0, width, height).also { padded.recycle() }
            }
        } catch (t: Throwable) {
            if (!padded.isRecycled) padded.recycle()
            null
        }
    }

    private fun releaseProjection() {
        CaptureBridge.detach(this)
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        val activeProjection = projection
        projection = null
        runCatching { activeProjection?.stop() }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(autojs6.mobile.studio.R.string.notification_channel_capture),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, autojs6.mobile.studio.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = getString(autojs6.mobile.studio.R.string.notification_capture_text)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(getString(autojs6.mobile.studio.R.string.notification_capture_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(ContextCompat.getColor(this, autojs6.mobile.studio.R.color.studio_lime))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(autojs6.mobile.studio.R.string.capture_stop), stop)
            .build()
    }

    companion object {
        const val ACTION_START = "autojs6.mobile.studio.capture.START"
        const val ACTION_STOP = "autojs6.mobile.studio.capture.STOP"
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_DATA = "data"
        private const val CHANNEL_ID = "studio_screen_capture"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}

object CaptureBridge {
    @Volatile
    private var service: ScreenCaptureService? = null

    fun attach(service: ScreenCaptureService) {
        this.service = service
    }

    fun detach(service: ScreenCaptureService) {
        if (this.service === service) this.service = null
    }

    fun isActive(): Boolean = service != null

    suspend fun capture(): Bitmap? = service?.capture()
}
