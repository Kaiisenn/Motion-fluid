package com.kaiisenn.motionfluid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.kaiisenn.motionfluid.Glyph

/** Ikon digambar sendiri pada bidang 24×24 supaya tajam dan ringan. */
@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) { drawGlyph(glyph, color) }
    }
}

private fun path(vararg points: Float, closed: Boolean = true) = Path().apply {
    moveTo(points[0], points[1])
    for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
    if (closed) close()
}

private fun DrawScope.drawGlyph(glyph: Glyph, color: Color) {
    val line = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun seg(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1, y1), Offset(x2, y2), 2f, StrokeCap.Round)
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Boolean = false) =
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r, r), style = if (fill) androidx.compose.ui.graphics.drawscope.Fill else line)
    fun arc(x: Float, y: Float, d: Float, start: Float, sweep: Float) =
        drawArc(color, start, sweep, false, Offset(x, y), Size(d, d), style = line)

    when (glyph) {
        Glyph.BOLT -> drawPath(path(13f, 2f, 5f, 13.5f, 11f, 13.5f, 10f, 22f, 19f, 10f, 13f, 10f), color)
        Glyph.BATTERY -> {
            box(2f, 7f, 18f, 10f, 3f)
            box(5f, 10f, 5f, 4f, 1f, fill = true)
            seg(22f, 11f, 22f, 13f)
        }
        Glyph.HEADPHONES -> {
            arc(4f, 4f, 16f, 180f, 180f)
            box(3f, 12f, 4f, 8f, 2f, fill = true)
            box(17f, 12f, 4f, 8f, 2f, fill = true)
        }
        Glyph.BELL, Glyph.BELL_OFF -> {
            arc(6f, 4f, 12f, 180f, 180f)
            seg(6f, 10f, 6f, 16f); seg(18f, 10f, 18f, 16f); seg(4f, 17f, 20f, 17f)
            arc(10f, 17f, 4f, 0f, 180f)
            if (glyph == Glyph.BELL_OFF) seg(4f, 3f, 20f, 21f)
        }
        Glyph.VIBRATE -> {
            box(8f, 3f, 8f, 18f, 2.5f)
            seg(4f, 8f, 4f, 16f); seg(20f, 8f, 20f, 16f)
        }
        Glyph.PLANE -> drawPath(path(12f, 2f, 13.5f, 9f, 22f, 14f, 22f, 16f, 13.5f, 13.5f, 13f, 19f, 16f, 21f, 16f, 22f, 12f, 21f, 8f, 22f, 8f, 21f, 11f, 19f, 10.5f, 13.5f, 2f, 16f, 2f, 14f, 10.5f, 9f), color)
        Glyph.MOON -> drawPath(
            Path().apply {
                moveTo(20f, 14f)
                cubicTo(14f, 17f, 7f, 10f, 10f, 4f)
                cubicTo(1f, 7f, 3f, 21f, 13f, 21f)
                cubicTo(16.5f, 21f, 19f, 18f, 20f, 14f)
                close()
            },
            color,
        )
        Glyph.WIFI -> {
            arc(1f, 5f, 22f, 225f, 90f)
            arc(5.5f, 10f, 13f, 225f, 90f)
            drawCircle(color, 2f, Offset(12f, 18.5f))
        }
        Glyph.TORCH -> {
            drawPath(path(7f, 3f, 17f, 3f, 17f, 7f, 14.5f, 10f, 14.5f, 21f, 9.5f, 21f, 9.5f, 10f, 7f, 7f), color, style = line)
            seg(12f, 12f, 12f, 14f)
        }
        Glyph.UNLOCK -> {
            box(5f, 11f, 14f, 10f, 3f)
            arc(8f, 3f, 8f, 180f, 180f)
            seg(8f, 7f, 8f, 11f)
        }
        Glyph.TIMER, Glyph.STOPWATCH -> {
            drawCircle(color, 8f, Offset(12f, 13f), style = line)
            seg(12f, 13f, 12f, 9f)
            seg(10f, 2f, 14f, 2f)
            if (glyph == Glyph.STOPWATCH) seg(18f, 7f, 20f, 5f)
        }
        Glyph.PHONE -> drawPath(
            Path().apply {
                moveTo(5f, 3f); lineTo(9f, 3f); lineTo(11f, 8f); lineTo(8.5f, 9.5f)
                cubicTo(10f, 13f, 11f, 14f, 14.5f, 15.5f)
                lineTo(16f, 13f); lineTo(21f, 15f); lineTo(21f, 19f)
                cubicTo(21f, 20f, 20f, 21f, 19f, 21f)
                cubicTo(10f, 21f, 3f, 14f, 3f, 5f)
                cubicTo(3f, 4f, 4f, 3f, 5f, 3f)
                close()
            },
            color,
        )
        Glyph.NAV -> drawPath(path(12f, 2f, 20f, 21f, 12f, 17f, 4f, 21f), color)
        Glyph.DOWNLOAD -> {
            seg(12f, 3f, 12f, 15f); seg(7f, 10f, 12f, 15f); seg(17f, 10f, 12f, 15f); seg(5f, 21f, 19f, 21f)
        }
        Glyph.MUSIC -> {
            drawCircle(color, 3f, Offset(7f, 18f)); drawCircle(color, 3f, Offset(18f, 16f))
            seg(10f, 18f, 10f, 5f); seg(21f, 16f, 21f, 3f); seg(10f, 5f, 21f, 3f)
        }
        Glyph.HOME -> {
            drawPath(path(3f, 11f, 12f, 3f, 21f, 11f, 21f, 21f, 14f, 21f, 14f, 15f, 10f, 15f, 10f, 21f, 3f, 21f), color, style = line)
        }
        Glyph.PALETTE -> {
            drawCircle(color, 9f, Offset(12f, 12f), style = line)
            drawCircle(color, 1.6f, Offset(8f, 10f)); drawCircle(color, 1.6f, Offset(12f, 7.5f)); drawCircle(color, 1.6f, Offset(16f, 10f))
        }
        Glyph.SPARK -> drawPath(path(12f, 2f, 14.5f, 9.5f, 22f, 12f, 14.5f, 14.5f, 12f, 22f, 9.5f, 14.5f, 2f, 12f, 9.5f, 9.5f), color)
        Glyph.MORE -> {
            seg(4f, 7f, 20f, 7f); seg(4f, 12f, 20f, 12f); seg(4f, 17f, 20f, 17f)
        }
        Glyph.PLAY -> drawPath(path(7f, 4f, 20f, 12f, 7f, 20f), color)
        Glyph.PAUSE -> {
            box(6f, 4f, 4f, 16f, 1.5f, fill = true); box(14f, 4f, 4f, 16f, 1.5f, fill = true)
        }
        Glyph.PREV -> {
            drawPath(path(12f, 5f, 3f, 12f, 12f, 19f), color); drawPath(path(21f, 5f, 12f, 12f, 21f, 19f), color)
        }
        Glyph.NEXT -> {
            drawPath(path(3f, 5f, 12f, 12f, 3f, 19f), color); drawPath(path(12f, 5f, 21f, 12f, 12f, 19f), color)
        }
        Glyph.CLOSE -> {
            seg(6f, 6f, 18f, 18f); seg(18f, 6f, 6f, 18f)
        }
        Glyph.SPEAKER -> {
            drawPath(path(3f, 9f, 7f, 9f, 12f, 5f, 12f, 19f, 7f, 15f, 3f, 15f), color)
            arc(9f, 7f, 10f, -55f, 110f)
            arc(7f, 3f, 18f, -52f, 104f)
        }
        Glyph.CAMERA -> {
            box(2f, 6f, 13f, 12f, 3f, fill = true)
            drawPath(path(16f, 10f, 22f, 6.5f, 22f, 17.5f, 16f, 14f), color)
        }
        Glyph.MIC -> {
            box(9f, 2f, 6f, 12f, 3f, fill = true)
            arc(5f, 4f, 14f, 0f, 180f)
            seg(12f, 18f, 12f, 22f)
        }
        Glyph.CHECK -> {
            seg(4f, 13f, 9f, 18f); seg(9f, 18f, 20f, 6f)
        }
        Glyph.EARBUDS -> {
            box(3f, 4f, 7f, 8f, 3.5f, fill = true); box(6.5f, 8f, 3.5f, 12f, 1.75f, fill = true)
            box(14f, 4f, 7f, 8f, 3.5f, fill = true); box(14f, 8f, 3.5f, 12f, 1.75f, fill = true)
        }
        Glyph.TURN_LEFT -> {
            seg(17f, 21f, 17f, 11f); seg(17f, 11f, 14f, 8f); seg(14f, 8f, 6f, 8f); seg(6f, 8f, 10f, 4f); seg(6f, 8f, 10f, 12f)
        }
        Glyph.TURN_RIGHT -> {
            seg(7f, 21f, 7f, 11f); seg(7f, 11f, 10f, 8f); seg(10f, 8f, 18f, 8f); seg(18f, 8f, 14f, 4f); seg(18f, 8f, 14f, 12f)
        }
        Glyph.STRAIGHT -> {
            seg(12f, 21f, 12f, 4f); seg(12f, 4f, 7f, 9f); seg(12f, 4f, 17f, 9f)
        }
    }
}
