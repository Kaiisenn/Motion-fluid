package com.kaiisenn.motionfluid

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.Display

enum class Tier { A, B, C }

data class DeviceProfile(
    val screenW: Int,
    val screenH: Int,
    val density: Float,
    val statusBarH: Int,
    val hole: Hole,
    val maxRefreshHz: Float,
    val fastModeId: Int,
    val tier: Tier,
)

@Suppress("DEPRECATION", "DiscouragedApi", "InternalInsetResource")
fun scanDevice(context: Context): DeviceProfile {
    val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    val metrics = DisplayMetrics().also { display.getRealMetrics(it) }
    val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
    val statusBarH = if (id > 0) context.resources.getDimensionPixelSize(id) else (24 * metrics.density).toInt()
    val rects = display.cutout?.boundingRects.orEmpty().map { Box(it.left, it.top, it.right, it.bottom) }

    val current = display.mode
    val fastest = display.supportedModes
        .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        .maxByOrNull { it.refreshRate } ?: current

    val power = context.getSystemService(PowerManager::class.java)
    val lowEnd = context.getSystemService(ActivityManager::class.java).isLowRamDevice ||
        power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    val tier = when {
        lowEnd -> Tier.C
        Build.VERSION.SDK_INT >= 33 && fastest.refreshRate >= 119f -> Tier.A
        else -> Tier.B
    }

    return DeviceProfile(
        metrics.widthPixels, metrics.heightPixels, metrics.density, statusBarH,
        classify(metrics.widthPixels, metrics.heightPixels, statusBarH, rects),
        fastest.refreshRate, fastest.modeId, tier,
    )
}
