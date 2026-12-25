package com.kaiisenn.motionfluid.ui

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toIntSize
import com.kaiisenn.motionfluid.Glyph
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val Ink = Color(0xFF070912)
val Accent = Color(0xFF7FE7FF)
val Muted = Color(0xFFB8BCC8)

/** Latar aurora yang bergerak pelan, sumber warna untuk efek kaca. */
@Composable
fun Aurora(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "aurora")
    val phase by transition.animateFloat(
        0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(22_000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(modifier.background(Ink)) {
        fun blob(color: Color, x: Float, y: Float, radius: Float) {
            val center = Offset(size.width * x, size.height * y)
            val r = size.width * radius
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, r), r, center)
        }
        blob(Color(0x996C5CE7), 0.2f + 0.15f * cos(phase), 0.15f + 0.06f * sin(phase), 0.85f)
        blob(Color(0x7700C2D1), 0.85f + 0.1f * sin(phase), 0.38f + 0.08f * cos(phase), 0.75f)
        blob(Color(0x66FF5FA2), 0.15f + 0.12f * sin(phase), 0.72f + 0.05f * cos(phase), 0.7f)
        blob(Color(0x553D7BFF), 0.75f + 0.14f * cos(phase), 0.95f + 0.04f * sin(phase), 0.8f)
    }
}

/** Isi layar direkam ke layer supaya bisa diburamkan di belakang kaca. */
class Backdrop(val layer: GraphicsLayer)

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

fun Modifier.backdropSource(backdrop: Backdrop) = drawWithContent {
    backdrop.layer.record { this@drawWithContent.drawContent() }
    drawLayer(backdrop.layer)
}

private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float strength;
half4 main(float2 xy) {
    float2 q = abs(xy - size * 0.5) - (size * 0.5 - radius);
    float inside = -(length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius);
    float edge = clamp(1.0 - inside / (radius * 0.9), 0.0, 1.0);
    float2 dir = normalize(xy - size * 0.5 + 0.001);
    float2 uv = xy - dir * edge * edge * strength;
    return content.eval(clamp(uv, float2(0.5), size - 0.5));
}
"""

@RequiresApi(31)
private fun lensEffect(width: Float, height: Float, radius: Float, density: Float): androidx.compose.ui.graphics.RenderEffect {
    val blur = android.graphics.RenderEffect.createBlurEffect(9f * density, 9f * density, Shader.TileMode.CLAMP)
    var effect = blur
    if (Build.VERSION.SDK_INT >= 33) {
        // Bila shader ditolak GPU, cukup pakai blur biasa.
        effect = runCatching {
            val shader = RuntimeShader(LENS)
            shader.setFloatUniform("size", width, height)
            shader.setFloatUniform("radius", radius)
            shader.setFloatUniform("strength", 18f * density)
            android.graphics.RenderEffect.createChainEffect(
                android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content"),
                blur,
            )
        }.getOrDefault(blur)
    }
    return effect.asComposeRenderEffect()
}

/** Kaca cair asli: buram dan membias isi di belakangnya (Android 12+). */
@Composable
fun Modifier.liquidBackdrop(backdrop: Backdrop, corner: Dp): Modifier {
    val blurred = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val cached = remember { arrayOf(Size.Zero) }
    return onGloballyPositioned { origin = it.positionInRoot() }
        .clip(RoundedCornerShape(corner))
        .drawBehind {
            if (Build.VERSION.SDK_INT >= 31) {
                if (cached[0] != size) {
                    blurred.renderEffect = lensEffect(size.width, size.height, corner.toPx().coerceAtMost(size.height / 2), density)
                    cached[0] = size
                }
                blurred.record(size = size.toIntSize()) {
                    translate(-origin.x, -origin.y) { drawLayer(backdrop.layer) }
                }
                drawLayer(blurred)
            } else {
                drawRect(Color(0xE6101320))
            }
        }
}

/** Permukaan kaca: tint, kilau atas, dan tepi terang. */
fun Modifier.glass(corner: Dp = 28.dp, tint: Float = 0.08f): Modifier {
    val shape = RoundedCornerShape(corner)
    return clip(shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = tint + 0.06f), Color.White.copy(alpha = tint * 0.6f))))
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.22f)),
            ),
            shape,
        )
}

/** Semua yang bisa diketuk ikut membal saat ditekan. */
@Composable
fun Modifier.bounceClick(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(0.45f, 700f), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

/** Muncul bertahap dari bawah. */
@Composable
fun Appear(index: Int, content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 55L)
        progress.animateTo(1f, spring(0.75f, 280f))
    }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * 36.dp.toPx()
        },
    ) { content() }
}

@Composable
fun GlassCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
fun GlassButton(label: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val fill = if (primary) {
        Brush.linearGradient(listOf(Color(0xFF6C5CE7), Color(0xFF00B7D1)))
    } else {
        Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))
    }
    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .bounceClick(enabled, onClick)
            .clip(shape)
            .background(fill)
            .border(1.dp, Color(0x40FFFFFF), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, textAlign = TextAlign.Center)
    }
}

@Composable
fun LiquidSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, spring(0.55f, 500f), label = "thumb")
    val track by animateColorAsState(if (checked) Color(0xFF3DD6A0) else Color(0x33FFFFFF), label = "track")
    Box(
        Modifier.size(50.dp, 30.dp).bounceClick { onChange(!checked) }.clip(CircleShape).background(track)
            .border(1.dp, Color(0x40FFFFFF), CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(26.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE4E9F5)))))
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        LiquidSwitch(checked, onChange)
    }
}

/** Slider kaca. Hanya geseran horizontal dan ketukan, jadi aman di daftar yang bisa digulir. */
@Composable
fun GlassSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    accent: Color = Accent,
    onDone: () -> Unit = {},
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var active by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (active) 1.4f else 1f, spring(0.45f, 600f), label = "grow")
    val span = range.endInclusive - range.start
    fun at(x: Float, width: Int) = range.start + (x / width.coerceAtLeast(1)).coerceIn(0f, 1f) * span

    Canvas(
        modifier.fillMaxWidth().height(28.dp)
            .pointerInput(range) {
                detectTapGestures(onTap = { change(at(it.x, size.width)); done() })
            }
            .pointerInput(range) {
                detectHorizontalDragGestures(
                    onDragStart = { active = true },
                    onDragEnd = { active = false; done() },
                    onDragCancel = { active = false },
                ) { event, _ ->
                    event.consume()
                    change(at(event.position.x, size.width))
                }
            },
    ) {
        val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
        val track = 6.dp.toPx()
        val top = center.y - track / 2
        drawRoundRect(Color(0x33FFFFFF), Offset(0f, top), Size(size.width, track), CornerRadius(track / 2))
        drawRoundRect(accent, Offset(0f, top), Size(size.width * fraction, track), CornerRadius(track / 2))
        val radius = 7.dp.toPx() * grow
        val x = (size.width * fraction).coerceIn(radius, (size.width - radius).coerceAtLeast(radius))
        drawCircle(Color.White, radius, Offset(x, center.y))
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(42.dp).glass(21.dp, 0.03f)) {
        val cell = maxWidth / options.size
        val x by animateDpAsState(cell * selected, spring(0.7f, 400f), label = "segment")
        Box(Modifier.offset(x = x).width(cell).fillMaxHeight().padding(3.dp).glass(18.dp, 0.2f))
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { i, label ->
                Box(Modifier.weight(1f).fillMaxHeight().bounceClick { onSelect(i) }, contentAlignment = Alignment.Center) {
                    Text(label, color = if (i == selected) Color.White else Muted, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Tab bar mengambang: indikatornya melar seperti cairan saat pindah. */
@Composable
fun LiquidTabBar(tabs: List<Pair<Glyph, String>>, selected: Int, backdrop: Backdrop, modifier: Modifier, onSelect: (Int) -> Unit) {
    Box(modifier.fillMaxWidth().height(68.dp).liquidBackdrop(backdrop, 34.dp).glass(34.dp, 0.06f)) {
        BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight().padding(5.dp)) {
            val cell = maxWidth / tabs.size
            val transition = updateTransition(selected, label = "tab")
            val left by transition.animateDp(
                transitionSpec = { spring(0.72f, if (targetState > initialState) 220f else 650f) },
                label = "left",
            ) { cell * it }
            val right by transition.animateDp(
                transitionSpec = { spring(0.72f, if (targetState > initialState) 650f else 220f) },
                label = "right",
            ) { cell * (it + 1) }
            Box(Modifier.offset(x = left).width((right - left).coerceAtLeast(20.dp)).fillMaxHeight().glass(29.dp, 0.18f))
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                tabs.forEachIndexed { i, (glyph, label) ->
                    val tint by animateColorAsState(if (i == selected) Color.White else Muted, label = "tint")
                    val lift by animateFloatAsState(if (i == selected) 1.15f else 1f, spring(0.4f, 500f), label = "lift")
                    Column(
                        Modifier.weight(1f).fillMaxHeight().bounceClick { onSelect(i) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        GlyphIcon(glyph, tint, Modifier.size(20.dp).graphicsLayer { scaleX = lift; scaleY = lift })
                        Text(label, color = tint, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}
