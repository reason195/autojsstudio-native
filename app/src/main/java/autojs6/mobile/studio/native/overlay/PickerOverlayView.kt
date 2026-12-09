package autojs6.mobile.studio.native.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

sealed class PickResult {
    data class Color(val hex: String, val x: Int, val y: Int) : PickResult()
    data class Region(val left: Int, val top: Int, val right: Int, val bottom: Int) : PickResult()
    data object Cancelled : PickResult()
}

enum class PickMode { COLOR, REGION }

/**
 * Full-screen overlay that samples or crops from a MediaProjection frame.
 * Touch coordinates are mapped back to source pixels.
 */
@android.annotation.SuppressLint("ViewConstructor") // Created programmatically only, never inflated.
class PickerOverlayView(
    context: Context,
    private val source: Bitmap,
    private val mode: PickMode,
    private val onResult: (PickResult) -> Unit,
) : View(context) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Color.WHITE
    }
    private val scrim = Paint().apply { color = Color.argb(120, 0, 0, 0) }
    private val chipBackground = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C6F36A")
    }
    private val chipText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#09100E")
        textSize = 13f * density
    }
    private val cancelBackground = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 17, 27, 24)
    }
    private val cancelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F2F5EF")
        textSize = 13f * density
        textAlign = Paint.Align.CENTER
    }

    private var downX = 0f
    private var downY = 0f
    private var downScreenX = 0f
    private var downScreenY = 0f
    private var currentX = -1f
    private var currentY = -1f
    private var currentScreenX = -1f
    private var currentScreenY = -1f
    private var dragging = false
    private val cancelRect = RectF()
    private val frameRect = RectF()
    private val regionRect = RectF()
    private val chipRect = RectF()
    private val srcRect = Rect()
    private val cancelLabel = context.getString(autojs6.mobile.studio.R.string.overlay_cancel)
    private var finished = false

    override fun onDraw(canvas: Canvas) {
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) return

        // Draw the frame in screen space so it lines up with the real display
        // even if the overlay window is offset (status bar / cutout / OEM).
        val loc = screenLocation()
        val (realW, realH) = DisplayGeometry.realSize(context)
        frameRect.set(-loc[0].toFloat(), -loc[1].toFloat(), realW - loc[0].toFloat(), realH - loc[1].toFloat())
        canvas.drawBitmap(source, null, frameRect, paint)

        if (mode == PickMode.REGION) {
            canvas.drawRect(0f, 0f, viewWidth, viewHeight, scrim)
            if (dragging || (currentX >= 0f && currentY >= 0f)) {
                val left = min(downX, currentX)
                val top = min(downY, currentY)
                val right = max(downX, currentX)
                val bottom = max(downY, currentY)
                if (right - left > 2f && bottom - top > 2f) {
                    val src = sourceRect(left, top, right, bottom)
                    regionRect.set(left, top, right, bottom)
                    canvas.drawBitmap(source, src, regionRect, paint)
                    stroke.color = Color.parseColor("#C6F36A")
                    stroke.strokeWidth = 2f * density
                    canvas.drawRect(left, top, right, bottom, stroke)
                    stroke.color = Color.WHITE
                    stroke.strokeWidth = 1.5f * density
                }
                drawChip(
                    canvas,
                    "${(right - left).toInt()} × ${(bottom - top).toInt()} px",
                    left,
                    top - 44f * density,
                )
            }
        } else {
            if (currentX >= 0f && currentY >= 0f) {
                val hex = sampleHexAtScreen(currentScreenX, currentScreenY)
                stroke.strokeWidth = 1f * density
                canvas.drawLine(0f, currentY, viewWidth, currentY, stroke)
                canvas.drawLine(currentX, 0f, currentX, viewHeight, stroke)
                stroke.strokeWidth = 2f * density
                canvas.drawCircle(currentX, currentY, 12f * density, stroke)
                drawChip(
                    canvas,
                    "$hex  (${sourceXFromScreen(currentScreenX)}, ${sourceYFromScreen(currentScreenY)})",
                    currentX + 18f * density,
                    currentY - 52f * density,
                )
            }
        }

        drawCancel(canvas, viewWidth)
    }

    private fun drawCancel(canvas: Canvas, viewWidth: Float) {
        val widthPx = 64f * density
        val heightPx = 32f * density
        val right = viewWidth - 16f * density
        cancelRect.set(right - widthPx, 28f * density, right, 28f * density + heightPx)
        canvas.drawRoundRect(cancelRect, 16f * density, 16f * density, cancelBackground)
        val baseline = cancelRect.centerY() - (cancelText.descent() + cancelText.ascent()) / 2f
        canvas.drawText(cancelLabel, cancelRect.centerX(), baseline, cancelText)
    }

    private fun drawChip(canvas: Canvas, text: String, x: Float, y: Float) {
        val padding = 8f * density
        val textWidth = chipText.measureText(text)
        val left = x.coerceIn(8f * density, width - textWidth - padding * 2 - 8f * density)
        val top = y.coerceIn(8f * density, height - 44f * density)
        val rect = chipRect.apply { set(left, top, left + textWidth + padding * 2, top + 30f * density) }
        canvas.drawRoundRect(rect, 8f * density, 8f * density, chipBackground)
        val baseline = rect.centerY() - (chipText.descent() + chipText.ascent()) / 2f
        canvas.drawText(text, left + padding, baseline, chipText)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (finished) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (cancelRect.contains(event.x, event.y)) {
                    finish(PickResult.Cancelled)
                    return true
                }
                downX = event.x
                downY = event.y
                val downScreen = toScreen(event)
                downScreenX = downScreen.first
                downScreenY = downScreen.second
                currentX = event.x
                currentY = event.y
                currentScreenX = downScreenX
                currentScreenY = downScreenY
                dragging = true
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                currentX = event.x
                currentY = event.y
                val screen = toScreen(event)
                currentScreenX = screen.first
                currentScreenY = screen.second
                invalidate()
            }

            MotionEvent.ACTION_UP -> {
                performClick()
                dragging = false
                currentX = event.x
                currentY = event.y
                val screen = toScreen(event)
                currentScreenX = screen.first
                currentScreenY = screen.second
                when (mode) {
                    PickMode.COLOR -> finish(
                        PickResult.Color(
                            sampleHexAtScreen(screen.first, screen.second),
                            sourceXFromScreen(screen.first),
                            sourceYFromScreen(screen.second),
                        ),
                    )

                    PickMode.REGION -> {
                        val left = sourceXFromScreen(min(downScreenX, screen.first))
                        val top = sourceYFromScreen(min(downScreenY, screen.second))
                        val right = sourceXFromScreen(max(downScreenX, screen.first))
                        val bottom = sourceYFromScreen(max(downScreenY, screen.second))
                        if (right - left < 8 || bottom - top < 8) {
                            dragging = false
                            invalidate()
                        } else {
                            finish(PickResult.Region(left, top, right, bottom))
                        }
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> finish(PickResult.Cancelled)
        }
        return true
    }

    private fun finish(result: PickResult) {
        if (finished) return
        finished = true
        onResult(result)
    }

    private fun toScreen(event: MotionEvent): Pair<Float, Float> {
        // rawX/rawY are already global display coordinates; fall back to
        // window location + local coords when OEMs report odd raw values.
        val location = screenLocation()
        val viaWindow = (event.x + location[0]) to (event.y + location[1])
        val raw = event.rawX to event.rawY
        val (w, h) = DisplayGeometry.realSize(context)
        val rawValid = raw.first in 0f..w.toFloat() && raw.second in 0f..h.toFloat() &&
            abs(raw.first - viaWindow.first) < 4f * density && abs(raw.second - viaWindow.second) < 4f * density
        return if (rawValid) raw else viaWindow
    }

    private fun sampleHexAtScreen(screenX: Float, screenY: Float): String {
        val x = sourceXFromScreen(screenX)
        val y = sourceYFromScreen(screenY)
        if (x !in 0 until source.width || y !in 0 until source.height) return "#000000"
        return String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and source.getPixel(x, y))
    }

    /**
     * Flyme (and some other OEMs) can scale/offset overlay windows. Use the
     * global touch coordinates and the physical display size so sampling is
     * independent of the window transform.
     */
    private fun sourceXFromScreen(screenX: Float): Int {
        val screenWidth = DisplayGeometry.realSize(context).first
        return (screenX * source.width.toFloat() / screenWidth)
            .toInt()
            .coerceIn(0, source.width - 1)
    }

    private fun sourceYFromScreen(screenY: Float): Int {
        val screenHeight = DisplayGeometry.realSize(context).second
        return (screenY * source.height.toFloat() / screenHeight)
            .toInt()
            .coerceIn(0, source.height - 1)
    }

    private fun sourceX(viewX: Float): Int = sourceXFromScreen(screenLocation()[0] + viewX)

    private fun sourceY(viewY: Float): Int = sourceYFromScreen(screenLocation()[1] + viewY)

    private val locationBuffer = IntArray(2)

    private fun screenLocation(): IntArray {
        getLocationOnScreen(locationBuffer)
        return locationBuffer
    }

    private fun sourceRect(left: Float, top: Float, right: Float, bottom: Float): Rect =
        srcRect.apply { set(sourceX(left), sourceY(top), sourceX(right), sourceY(bottom)) }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
