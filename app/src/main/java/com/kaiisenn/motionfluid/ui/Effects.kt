package com.kaiisenn.motionfluid.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaiisenn.motionfluid.Glyph
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val TURN = (2 * PI).toFloat()

/** Angka yang menggulung: hanya karakter yang berubah yang bergerak. */
@Composable
fun RollingText(text: String, color: Color, size: Int, weight: FontWeight = FontWeight.SemiBold) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { i, char ->
            // Kunci dihitung dari kanan supaya digit tidak tertukar saat panjangnya berubah.
            key(text.length - i) {
                AnimatedContent(
                    targetState = char,
                    transitionSpec = {
                        (slideInVertically(spring(0.75f, 500f)) { it * 2 / 3 } + fadeIn(tween(160))) togetherWith
                            (slideOutVertically(tween(160)) { -it * 2 / 3 } + fadeOut(tween(110))) using SizeTransform(clip = false)
                    },
                    label = "digit",
                ) { value ->
                    Text(
                        value.toString(), color = color, fontSize = size.sp, fontWeight = weight, maxLines = 1,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
}

/** Gelombang suara. Diam saat dijeda. */
@Composable
fun Wave(playing: Boolean, colors: List<Color>, bars: Int, modifier: Modifier) {
    if (!playing) {
        Canvas(modifier) { waveBars(colors, bars) { 0.14f } }
        return
    }
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(0f, TURN, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Canvas(modifier) {
        waveBars(colors, bars) { i ->
            val envelope = 0.45f + 0.55f * sin(PI.toFloat() * (i + 0.5f) / bars)
            (0.18f + 0.82f * abs(sin(phase * (1 + i % 3) + i * 1.7f))) * envelope
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.waveBars(colors: List<Color>, bars: Int, level: (Int) -> Float) {
    val w = size.width / (bars * 2 - 1)
    for (i in 0 until bars) {
        val h = (size.height * level(i)).coerceAtLeast(w)
        val color = colors[(i * colors.size / bars).coerceIn(0, colors.lastIndex)]
        drawRoundRect(color, Offset(i * 2 * w, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
    }
}

/** Cincin sisa waktu dengan jarum. */
@Composable
fun TimerRing(fraction: Float, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.11f
        val inset = stroke / 2
        val box = Size(size.width - stroke, size.height - stroke)
        drawArc(color.copy(alpha = 0.3f), 0f, 360f, false, Offset(inset, inset), box, style = Stroke(stroke))
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        drawArc(color, -90f, sweep, false, Offset(inset, inset), box, style = Stroke(stroke, cap = StrokeCap.Round))
        val angle = (sweep - 90f) * PI.toFloat() / 180f
        val tip = Offset(center.x + cos(angle) * size.width * 0.24f, center.y + sin(angle) * size.height * 0.24f)
        drawLine(color, center, tip, stroke, StrokeCap.Round)
    }
}

/** Baterai yang terisi dari nol ke tingkat saat ini. */
@Composable
fun BatteryIcon(level: Int, color: Color, modifier: Modifier) {
    val fill = remember { Animatable(0f) }
    LaunchedEffect(level) { fill.animateTo(level.coerceIn(0, 100) / 100f, spring(0.8f, 90f)) }
    Canvas(modifier) {
        val body = Size(size.width * 0.9f, size.height)
        val radius = CornerRadius(size.height * 0.3f)
        drawRoundRect(color.copy(alpha = 0.35f), size = body, cornerRadius = radius)
        val pad = size.height * 0.14f
        drawRoundRect(
            color, Offset(pad, pad), Size(((body.width - 2 * pad) * fill.value).coerceAtLeast(0f), body.height - 2 * pad),
            CornerRadius(size.height * 0.18f),
        )
        drawRoundRect(color.copy(alpha = 0.5f), Offset(size.width * 0.93f, size.height * 0.3f), Size(size.width * 0.07f, size.height * 0.4f), radius)
    }
}

/** Lonceng berayun; [muted] menambah kapsul merah yang melebar. */
@Composable
fun SwingBell(muted: Boolean, height: Dp) {
    val swing = remember { Animatable(0f) }
    val stretch = remember { Animatable(1f) }
    LaunchedEffect(muted) {
        if (muted) {
            stretch.animateTo(1.9f, spring(0.55f, 320f))
        }
        listOf(24f, -20f, 15f, -10f, 5f, 0f).forEach { swing.animateTo(it, tween(95)) }
    }
    val icon: @Composable () -> Unit = {
        GlyphIcon(
            if (muted) Glyph.BELL_OFF else Glyph.BELL, Color.White,
            Modifier.size(height * 0.72f).graphicsLayer {
                rotationZ = swing.value
                transformOrigin = TransformOrigin(0.5f, 0.1f)
            },
        )
    }
    if (muted) {
        Box(
            Modifier.size(height * stretch.value, height).clip(CircleShape).background(Color(0xFFFF3B30)),
            contentAlignment = Alignment.Center,
        ) { icon() }
    } else {
        icon()
    }
}

/** Animasi buka kunci: bola garis berputar lalu menjadi centang di dalam cincin. */
@Composable
fun UnlockOrb(size: Dp) {
    val spin = remember { Animatable(0f) }
    val done = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        spin.animateTo(1f, tween(1100, easing = LinearEasing))
        done.animateTo(1f, spring(0.6f, 220f))
    }
    val green = Color(0xFF62F08C)
    Canvas(Modifier.size(size)) {
        val stroke = this.size.minDimension * 0.055f
        val radius = this.size.minDimension / 2 - stroke
        val orb = (1f - done.value).coerceIn(0f, 1f)
        if (orb > 0.01f) {
            for (i in 0..3) {
                val squeeze = abs(cos(spin.value * TURN + i * 0.8f)).coerceAtLeast(0.08f)
                rotate(spin.value * 200f + i * 45f) {
                    drawOval(
                        green.copy(alpha = orb * 0.75f), Offset(center.x - radius * squeeze, center.y - radius),
                        Size(radius * 2 * squeeze, radius * 2), style = Stroke(stroke * 0.7f),
                    )
                }
            }
        }
        val t = done.value.coerceIn(0f, 1f)
        if (t > 0.01f) {
            drawArc(
                green, -90f, 360f * t, false, Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val a = Offset(center.x - radius * 0.45f, center.y + radius * 0.02f)
            val b = Offset(center.x - radius * 0.1f, center.y + radius * 0.36f)
            val c = Offset(center.x + radius * 0.48f, center.y - radius * 0.32f)
            val first = (t * 2).coerceAtMost(1f)
            val second = (t * 2 - 1).coerceIn(0f, 1f)
            drawLine(green, a, a + (b - a) * first, stroke * 1.3f, StrokeCap.Round)
            if (second > 0f) drawLine(green, b, b + (c - b) * second, stroke * 1.3f, StrokeCap.Round)
        }
    }
}

/** Kartu pembayaran berputar satu kali lalu muncul centang. */
@Composable
fun PayCard(width: Dp, animate: Boolean) {
    val turn = remember { Animatable(if (animate) 0f else 1f) }
    val tick = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        turn.animateTo(1f, spring(0.75f, 90f))
        tick.animateTo(1f, spring(0.45f, 400f))
    }
    val height = width * 0.62f
    val shape = RoundedCornerShape(width * 0.1f)
    Box(
        Modifier.size(width, height)
            .graphicsLayer {
                rotationY = turn.value * 360f
                cameraDistance = 14f * density
            }
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFFE9E4D6), Color(0xFFB9C7E6), Color(0xFF8F7CF0))))
            .border(1.dp, Color(0x88FFFFFF), shape),
    ) {
        Canvas(Modifier.size(width, height)) {
            val chip = Size(size.width * 0.17f, size.height * 0.2f)
            drawRoundRect(Color(0xCCB8922E), Offset(size.width * 0.12f, size.height * 0.34f), chip, CornerRadius(chip.height * 0.25f))
            drawCircle(Color(0x66FFFFFF), size.height * 0.16f, Offset(size.width * 0.72f, size.height * 0.68f))
            drawCircle(Color(0x66FFFFFF), size.height * 0.16f, Offset(size.width * 0.83f, size.height * 0.68f))
        }
    }
    if (width > 40.dp) {
        GlyphIcon(Glyph.CHECK, Color.White, Modifier.size(20.dp).graphicsLayer { scaleX = tick.value; scaleY = tick.value })
    }
}

/** Tombol bulat bergaya kartu panggilan dan timer. */
@Composable
fun RoundButton(glyph: Glyph, background: Color, tint: Color = Color.White, size: Dp = 40.dp, turn: Float = 0f, onClick: () -> Unit) {
    Box(
        Modifier.size(size).bounceClick(onClick = onClick).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, tint, Modifier.size(size * 0.5f).rotate(turn)) }
}

/** Tombol berhenti: cincin putih berisi kotak merah yang berdenyut. */
@Composable
fun StopButton(size: Dp = 40.dp, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "stop")
    val beat by transition.animateFloat(0.82f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "beat")
    Box(
        Modifier.size(size).bounceClick(onClick = onClick).border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size * 0.42f).graphicsLayer { scaleX = beat; scaleY = beat }
                .clip(RoundedCornerShape(size * 0.1f)).background(Color(0xFFFF453A)),
        )
    }
}

/** Titik rekam yang berkedip. */
@Composable
fun RecordDot(size: Dp) {
    val transition = rememberInfiniteTransition(label = "rec")
    val glow by transition.animateFloat(1f, 0.35f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "glow")
    Box(Modifier.width(size).size(size).graphicsLayer { alpha = glow }.clip(CircleShape).background(Color(0xFFFF453A)))
}

/** Sampul yang berbalik setiap kali lagunya berganti. */
@Composable
fun FlipOnChange(token: String, content: @Composable () -> Unit) {
    val turn = remember { Animatable(0f) }
    val first = remember { token }
    LaunchedEffect(token) {
        if (token != first || turn.value != 0f) {
            turn.snapTo(-90f)
            delay(30)
            turn.animateTo(0f, spring(0.6f, 200f))
        }
    }
    Box(
        Modifier.graphicsLayer {
            rotationY = turn.value
            cameraDistance = 12f * density
        },
    ) { content() }
}
