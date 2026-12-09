package autojs6.mobile.studio.native.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import autojs6.mobile.studio.MainActivity
import autojs6.mobile.studio.R
import autojs6.mobile.studio.native.capture.CaptureBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Floating control bubble (SYSTEM_ALERT_WINDOW) plus color/region picking.
 * The bubble is intentionally minimal; the full workbench stays in the app.
 */
class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var bubble: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panel: LinearLayout? = null
    private var pickerView: PickerOverlayView? = null
    private var pickerBitmap: Bitmap? = null
    private var picking = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        createChannel()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        running = true
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            toast(getString(R.string.overlay_no_permission))
            stopSelf()
            return START_NOT_STICKY
        }
        showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        snapAnimator?.cancel()
        snapAnimator = null
        bubble?.removeCallbacks(sleepRunnable)
        removePicker()
        panel?.let { runCatching { windowManager.removeView(it) } }
        panel = null
        bubble?.let { runCatching { windowManager.removeView(it) } }
        bubble = null
        scope.cancel()
        super.onDestroy()
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // performClick() is called on tap in ACTION_UP.
    private fun showBubble() {
        if (bubble != null) return
        val size = dp(56)
        val view = TextView(this).apply {
            text = "⌁"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#09100E"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#C6F36A"))
                setStroke(dp(2), Color.parseColor("#2E3B35"))
            }
            elevation = dp(8).toFloat()
        }
        val params = WindowManager.LayoutParams(
            size,
            size,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(240)
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    wake(view)
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    params.x = (startX + (event.rawX - downRawX).toInt())
                        .coerceIn(0, screenWidth() - view.width.coerceAtLeast(size))
                    params.y = (startY + (event.rawY - downRawY).toInt())
                        .coerceIn(0, screenHeight() - view.height.coerceAtLeast(size))
                    runCatching { windowManager.updateViewLayout(view, params) }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - downRawX) > dp(8) || abs(event.rawY - downRawY) > dp(8)
                    if (!moved) {
                        view.performClick()
                        togglePanel()
                    } else {
                        snapToEdge(view, params)
                    }
                    scheduleSleep(view)
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    snapToEdge(view, params)
                    scheduleSleep(view)
                    true
                }

                else -> false
            }
        }

        bubbleParams = params
        runCatching {
            windowManager.addView(view, params)
            bubble = view
            view.post {
                clampWindow(view, params)
                snapToEdge(view, params)
                scheduleSleep(view)
            }
        }.onFailure {
            toast(getString(R.string.overlay_add_failed, it.message.orEmpty()))
            stopSelf()
        }
    }

    private var snapAnimator: android.animation.ValueAnimator? = null
    private val sleepRunnable = Runnable {
        bubble?.takeIf { panel == null && pickerView == null }
            ?.animate()?.alpha(SLEEP_ALPHA)?.setDuration(300)?.start()
    }

    private fun wake(view: View) {
        view.removeCallbacks(sleepRunnable)
        view.animate().cancel()
        view.alpha = 1f
    }

    private fun scheduleSleep(view: View) {
        view.removeCallbacks(sleepRunnable)
        view.postDelayed(sleepRunnable, SLEEP_DELAY_MS)
    }

    /** Animate the bubble to the nearest horizontal screen edge. */
    private fun snapToEdge(view: View, params: WindowManager.LayoutParams) {
        val w = view.width.coerceAtLeast(dp(56))
        val maxX = (screenWidth() - w).coerceAtLeast(0)
        val target = if (params.x + w / 2 < screenWidth() / 2) 0 else maxX
        params.y = params.y.coerceIn(0, (screenHeight() - view.height).coerceAtLeast(0))
        snapAnimator?.cancel()
        snapAnimator = android.animation.ValueAnimator.ofInt(params.x, target).apply {
            duration = 220
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                if (view.isAttachedToWindow) {
                    params.x = it.animatedValue as Int
                    runCatching { windowManager.updateViewLayout(view, params) }
                }
            }
            start()
        }
    }

    private fun clampWindow(view: View, params: WindowManager.LayoutParams) {
        val maxX = (screenWidth() - view.width).coerceAtLeast(0)
        val maxY = (screenHeight() - view.height).coerceAtLeast(0)
        params.x = params.x.coerceIn(0, maxX)
        params.y = params.y.coerceIn(0, maxY)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun togglePanel() {
        if (panel != null) {
            hidePanel()
            return
        }
        val anchor = bubbleParams ?: return
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#F2111B18"))
                setStroke(dp(1), Color.parseColor("#263630"))
            }
            setPadding(dp(8), dp(8), dp(8), dp(8))
            elevation = dp(10).toFloat()
        }
        layout.addView(actionButton(getString(R.string.overlay_action_pick)) {
            hidePanel()
            startPicker(PickMode.COLOR)
        })
        layout.addView(actionButton(getString(R.string.overlay_action_crop)) {
            hidePanel()
            startPicker(PickMode.REGION)
        })
        layout.addView(actionButton(getString(R.string.overlay_action_stop)) {
            stopSelf()
        })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = anchor.x.coerceIn(0, screenWidth() - dp(180))
            y = (anchor.y + dp(70)).coerceIn(0, screenHeight() - dp(160))
        }
        runCatching {
            windowManager.addView(layout, params)
            panel = layout
            layout.post { clampWindow(layout, params) }
        }
    }

    private fun hidePanel() {
        panel?.let { runCatching { windowManager.removeView(it) } }
        panel = null
        bubble?.let { scheduleSleep(it) }
    }

    private fun actionButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.parseColor("#C6F36A"))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { onClick() }
        }

    private fun startPicker(mode: PickMode) {
        if (picking || pickerView != null) return
        if (!CaptureBridge.isActive()) {
            toast(getString(R.string.overlay_need_capture))
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            runCatching { startActivity(intent) }
            return
        }
        picking = true
        scope.launch {
            // Let the panel/list removal be committed before the frame is read.
            kotlinx.coroutines.delay(250)
            val bitmap = runCatching { CaptureBridge.capture() }.getOrNull()
            picking = false
            if (bitmap == null) {
                toast(getString(R.string.overlay_frame_empty))
                return@launch
            }
            addPicker(bitmap, mode)
        }
    }

    private fun addPicker(bitmap: Bitmap, mode: PickMode) {
        removePicker()
        pickerBitmap = bitmap
        val view = PickerOverlayView(this, bitmap, mode) { result ->
            removePickerViewOnly()
            handlePick(result, bitmap)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        runCatching {
            windowManager.addView(view, params)
            pickerView = view
        }.onFailure {
            toast(getString(R.string.overlay_picker_failed, it.message.orEmpty()))
            removePicker()
        }
    }

    private fun handlePick(result: PickResult, bitmap: Bitmap) {
        when (result) {
            is PickResult.Color -> {
                copyToClipboard(result.hex)
                toast(getString(R.string.overlay_color_copied, result.hex, result.x, result.y))
            }

            is PickResult.Region -> {
                runCatching {
                    val width = result.right - result.left
                    val height = result.bottom - result.top
                    val cropped = Bitmap.createBitmap(bitmap, result.left, result.top, width, height)
                    val file = savePng(cropped)
                    cropped.recycle()
                    copyToClipboard(file.absolutePath)
                    toast(getString(R.string.overlay_crop_saved, width, height, file.absolutePath))
                }.onFailure {
                    toast(getString(R.string.overlay_crop_failed, it.message.orEmpty()))
                }
            }

            PickResult.Cancelled -> toast(getString(R.string.overlay_pick_cancelled))
        }
        pickerBitmap?.let { if (!it.isRecycled) it.recycle() }
        pickerBitmap = null
    }

    private fun removePickerViewOnly() {
        pickerView?.let { runCatching { windowManager.removeView(it) } }
        pickerView = null
    }

    private fun removePicker() {
        removePickerViewOnly()
        pickerBitmap?.let { if (!it.isRecycled) it.recycle() }
        pickerBitmap = null
    }

    private fun savePng(bitmap: Bitmap): File {
        val directory = File(cacheDir, "picks").apply { mkdirs() }
        val file = File(directory, "pick_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        return file
    }

    private fun copyToClipboard(value: String) {
        val manager = getSystemService(ClipboardManager::class.java)
        manager.setPrimaryClip(ClipData.newPlainText("AutoJs6 Studio", value))
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun screenWidth(): Int = DisplayGeometry.realSize(this).first

    private fun screenHeight(): Int = DisplayGeometry.realSize(this).second

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Rotation / density change: keep bubble on screen and on an edge.
        val view = bubble ?: return
        val params = bubbleParams ?: return
        hidePanel()
        view.post {
            clampWindow(view, params)
            snapToEdge(view, params)
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_overlay),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            2,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(getString(R.string.notification_overlay_title))
            .setContentText(getString(R.string.notification_overlay_text))
            .setOngoing(true)
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.overlay_stop), stop)
            .build()
    }

    companion object {
        const val ACTION_STOP = "autojs6.mobile.studio.overlay.STOP"
        private const val CHANNEL_ID = "studio_overlay"
        private const val NOTIFICATION_ID = 4102
        private const val SLEEP_ALPHA = 0.45f
        private const val SLEEP_DELAY_MS = 3_000L

        @Volatile
        var running: Boolean = false
            internal set

        fun isRunning(): Boolean = running

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, OverlayService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
