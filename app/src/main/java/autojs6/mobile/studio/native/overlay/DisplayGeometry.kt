package autojs6.mobile.studio.native.overlay

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * Physical display size in the *current* rotation, including status bar,
 * navigation bar and display cutout. This matches the MediaProjection frame
 * produced by ScreenCaptureService (maximumWindowMetrics), unlike
 * resources.displayMetrics which excludes system decorations on many devices.
 */
internal object DisplayGeometry {
    fun realSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            return b.width().coerceAtLeast(1) to b.height().coerceAtLeast(1)
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
    }
}
