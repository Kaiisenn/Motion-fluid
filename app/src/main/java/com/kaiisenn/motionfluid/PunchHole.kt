package com.kaiisenn.motionfluid

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
}

enum class HoleKind { NONE, CENTER, CORNER_LEFT, CORNER_RIGHT, WIDE, SIDE_LEFT, SIDE_RIGHT, UNRELIABLE }

data class Hole(val kind: HoleKind, val box: Box? = null)

fun classify(screenW: Int, screenH: Int, statusBarH: Int, rects: List<Box>): Hole {
    if (rects.isEmpty()) return Hole(HoleKind.NONE)
    if (screenW > screenH) {
        rects.firstOrNull { it.left <= 0 && it.width < screenW / 4 }
            ?.let { return Hole(HoleKind.SIDE_LEFT, it) }
        rects.firstOrNull { it.right >= screenW && it.width < screenW / 4 }
            ?.let { return Hole(HoleKind.SIDE_RIGHT, it) }
    }
    val top = rects.filter { it.top < screenH / 10 }.minByOrNull { it.top }
        ?: return Hole(HoleKind.NONE)
    if (top.width > screenW / 2 || top.height > statusBarH * 2) return Hole(HoleKind.UNRELIABLE)
    return when {
        top.centerX < screenW / 3 -> Hole(HoleKind.CORNER_LEFT, top)
        top.centerX > screenW * 2 / 3 -> Hole(HoleKind.CORNER_RIGHT, top)
        top.width > top.height * 1.6f -> Hole(HoleKind.WIDE, top)
        else -> Hole(HoleKind.CENTER, top)
    }
}

enum class Align { START, CENTER, END }

/** Semua ukuran dalam piksel. x adalah jarak sesuai gravity [align]. */
data class IslandLayout(
    val align: Align,
    val x: Int,
    val y: Int,
    val compactW: Int,
    val compactH: Int,
    val expandedW: Int,
    val expandedH: Int,
    val gap: Int,
    val vertical: Boolean,
    /** Tebal pil (sisi pendek), sama di portrait maupun landscape. */
    val thickness: Int,
)

data class Calibration(val offsetX: Float = 0f, val offsetY: Float = 0f, val scale: Float = 1f)

fun layoutFor(
    screenW: Int,
    screenH: Int,
    density: Float,
    statusBarH: Int,
    hole: Hole,
    calibration: Calibration,
): IslandLayout {
    fun dp(v: Int) = (v * density).roundToInt()
    val box = hole.box
    val side = hole.kind == HoleKind.SIDE_LEFT || hole.kind == HoleKind.SIDE_RIGHT
    val rawThickness = if (box == null) dp(30) else if (side) box.width else box.height
    val thickness = (rawThickness.coerceIn(dp(28), dp(40)) * calibration.scale).roundToInt()
    val expandedW = min(screenW - dp(16), dp(360))
    val expandedH = thickness + dp(112)

    if (side && box != null) {
        val long = max(box.height + dp(88), dp(120))
        val align = if (hole.kind == HoleKind.SIDE_LEFT) Align.START else Align.END
        val distance = if (align == Align.START) box.centerX else screenW - box.centerX
        return IslandLayout(
            align, max(0, distance - thickness / 2), max(0, box.centerY - long / 2),
            thickness, long, expandedW, expandedH, box.height, vertical = true, thickness = thickness,
        )
    }

    val landscape = screenW > screenH
    val offX = if (landscape) 0 else (calibration.offsetX * screenW).roundToInt()
    val offY = if (landscape) 0 else (calibration.offsetY * screenH).roundToInt()
    val y = max(0, (if (box == null) statusBarH else box.centerY - thickness / 2) + offY)
    val gap = box?.width ?: 0

    return when (hole.kind) {
        HoleKind.CORNER_LEFT, HoleKind.CORNER_RIGHT -> {
            val start = hole.kind == HoleKind.CORNER_LEFT
            val distance = if (start) box!!.centerX else screenW - box!!.centerX
            val x = max(dp(8), distance - thickness / 2) + if (start) offX else -offX
            val safeX = max(0, x)
            IslandLayout(
                if (start) Align.START else Align.END, safeX, y,
                min(gap + dp(116), screenW - safeX), thickness,
                min(expandedW, screenW - safeX - dp(8)), expandedH, gap, vertical = false, thickness = thickness,
            )
        }
        else -> {
            val x = (if (box == null) 0 else box.centerX - screenW / 2) + offX
            IslandLayout(
                Align.CENTER, x, y,
                min(max(gap + dp(104), dp(132)), expandedW), thickness,
                expandedW, expandedH, gap, vertical = false, thickness = thickness,
            )
        }
    }
}
