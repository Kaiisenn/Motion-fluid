package com.kaiisenn.motionfluid.ui

import android.media.session.MediaController
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.kaiisenn.motionfluid.Align
import com.kaiisenn.motionfluid.AppSettings
import com.kaiisenn.motionfluid.DEFAULT_ACCENT
import com.kaiisenn.motionfluid.IslandItem
import com.kaiisenn.motionfluid.IslandStyle
import com.kaiisenn.motionfluid.Kind
import com.kaiisenn.motionfluid.Swipe
import com.kaiisenn.motionfluid.Tier
import com.kaiisenn.motionfluid.UiModel
import com.kaiisenn.motionfluid.classifySwipe
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

interface IslandCallbacks {
    fun onTap()
    fun expand()
    fun collapse()
    fun dismiss()
    fun hide()
    fun touched()
    fun startTimer(minutes: Int)
    fun startStopwatch()
    fun torchOn()
    fun launchApp(packageName: String)
    fun openOutput(packageName: String)
}

fun accentFor(item: IslandItem?, settings: AppSettings): Color =
    Color(if (settings.accent != 0) settings.accent else item?.accent ?: DEFAULT_ACCENT)

/** Kulit island: hitam, kaca, atau berwarna. Bagian atas tetap gelap agar menyatu dengan kamera. */
fun Modifier.islandSurface(settings: AppSettings, accent: Color, shape: Shape): Modifier {
    val (body, rim) = skinBrushes(settings, accent)
    return clip(shape).background(body).border(1.dp, rim, shape)
}

/** Kulit yang sama, tetapi sudutnya dibaca di fase gambar: animasi tanpa rekomposisi tiap frame. */
private fun Modifier.islandSkin(settings: AppSettings, accent: Color, corner: () -> Float): Modifier {
    val (body, rim) = skinBrushes(settings, accent)
    return graphicsLayer {
        clip = true
        shape = RoundedCornerShape(corner().coerceAtLeast(0f))
    }.drawWithContent {
        val line = 1.dp.toPx()
        val radius = (corner().coerceIn(0f, size.minDimension / 2) - line / 2).coerceAtLeast(0f)
        drawRect(body)
        drawContent()
        drawRoundRect(rim, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(radius), style = Stroke(line))
    }
}

private fun skinBrushes(settings: AppSettings, accent: Color): Pair<Brush, Brush> {
    val a = settings.opacity
    val body = when (settings.style) {
        IslandStyle.BLACK -> Brush.verticalGradient(listOf(Color.Black, Color.Black, Color(0xF50B0D12)))
        IslandStyle.GLASS -> Brush.verticalGradient(
            listOf(Color.Black, Color(0xFF10131C).copy(alpha = a), Color(0xFF2A3146).copy(alpha = a * 0.85f)),
        )
        IslandStyle.TINT -> Brush.verticalGradient(
            listOf(Color.Black, lerp(Color.Black, accent, 0.16f).copy(alpha = a), lerp(Color.Black, accent, 0.38f).copy(alpha = a)),
        )
    }
    val rim = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (settings.style == IslandStyle.GLASS) 0.42f else 0.14f),
            Color.White.copy(alpha = 0.03f),
            if (settings.glow) accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f),
        ),
        start = Offset.Zero,
        end = Offset.Infinite,
    )
    return body to rim
}

@Composable
fun Island(models: StateFlow<UiModel?>, callbacks: IslandCallbacks, onSettled: (UiModel) -> Unit) {
    val state by models.collectAsState()
    val model = state ?: return
    val current by rememberUpdatedState(model)
    val cb by rememberUpdatedState(callbacks)

    // Isi yang sedang tampil; tertinggal sebentar dari model selagi bentuknya berubah.
    var shown by remember { mutableStateOf(model) }
    var second by remember { mutableStateOf(model.bubble) }
    val width = remember { Animatable(model.layout.thickness.toFloat()) }
    val height = remember { Animatable(model.layout.thickness.toFloat()) }
    val alpha = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val split = remember { Animatable(0f) }
    val top = remember { Animatable(model.top.toFloat()) }
    val corner = remember { Animatable(model.layout.thickness / 2f) }
    val density = LocalDensity.current
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed) 0.95f else 1f, spring(0.45f, 700f), label = "press")
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val context = LocalContext.current
    val drawn by remember { derivedStateOf { alpha.value > 0.01f } }

    LaunchedEffect(model) {
        val motion = model.settings.motion
        val speed = model.settings.speed
        val stiffness = motion.stiffness * speed * speed
        val calm = model.tier == Tier.C
        val pill = model.layout.thickness / 2f
        val before = shown
        val otherActivity = before.item?.key != model.item?.key
        val otherFace = otherActivity || before.expanded != model.expanded || before.item?.scene != model.item?.scene

        if (model.visible && otherFace) {
            if (alpha.value <= 0.5f) {
                reveal.snapTo(0f)
            } else if (reveal.value > 0.5f) {
                // Hanya sekali: pembaruan yang datang di tengah jalan langsung menuju tampilan baru.
                reveal.animateTo(0f, tween(90))
                if (otherActivity && !calm && !model.layout.vertical) {
                    // Ganti aktivitas: kembali ke pil polos dulu, baru melebar lagi.
                    val bare = min(model.layout.compactW, max(model.layout.gap + model.layout.thickness, model.layout.thickness * 3))
                    val quick = tween<Float>((170 / speed).toInt(), easing = FastOutSlowInEasing)
                    coroutineScope {
                        launch { width.animateTo(bare.toFloat(), quick) }
                        launch { height.animateTo(model.layout.thickness.toFloat(), quick) }
                        launch { corner.animateTo(pill, quick) }
                    }
                }
            }
        }
        if (model.visible) shown = model
        if (model.bubble != null) second = model.bubble

        coroutineScope {
            val growing = model.width >= width.value
            // Saat mengecil jangan terlalu memantul supaya pil tidak lebih kecil dari kamera.
            val damping = if (growing) motion.damping * 0.92f else maxOf(motion.damping, 0.9f)
            val spec: AnimationSpec<Float> = if (calm) tween(200) else spring(damping, stiffness)
            // Tinggi sedikit menyusul lebar supaya perubahan bentuknya terasa cair.
            val follow: AnimationSpec<Float> = if (calm) tween(200) else spring(damping, stiffness * 0.8f)
            val radius = if (model.expanded) with(density) { model.settings.corner.dp.toPx() } else pill
            launch { width.animateTo(model.width.toFloat(), spec) }
            launch { height.animateTo(model.height.toFloat(), follow) }
            launch { corner.animateTo(radius, spring(1f, stiffness)) }
            // Saat tersembunyi (misalnya rotasi) langsung pindah, tidak meluncur.
            launch { if (alpha.value < 0.05f) top.snapTo(model.top.toFloat()) else top.animateTo(model.top.toFloat(), follow) }
            launch { alpha.animateTo(if (model.visible) 1f else 0f, tween(110)) }
            launch { reveal.animateTo(if (model.visible) 1f else 0f, tween(if (model.visible) 240 else 90, delayMillis = if (otherFace) 40 else 0)) }
            launch {
                split.animateTo(if (model.bubble != null) 1f else 0f, spring(0.72f, 170f * speed * speed))
                if (model.bubble == null) second = null
            }
        }
        onSettled(model)
    }

    // Posisi absolut: kiri tetap kiri walau bahasa HP kanan-ke-kiri.
    val alignment = when (model.layout.align) {
        Align.START -> AbsoluteAlignment.TopLeft
        Align.CENTER -> Alignment.TopCenter
        Align.END -> AbsoluteAlignment.TopRight
    }
    val offsetX = (if (model.layout.align == Align.END) -model.layout.x else model.layout.x).toFloat()
    val accent = accentFor(shown.item, model.settings)
    val side = model.layout.thickness.toFloat()

    /** Pusat gelembung relatif terhadap pusat island; meluncur keluar dari ujung kanan pil. */
    fun bubbleCenter() = width.value / 2f - side / 2f + split.value * side * 1.25f

    fun haptic() {
        if (current.settings.haptics) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    fun swipe(direction: Swipe) {
        val now = current
        val item = now.item ?: return
        val token = item.mediaToken
        cb.touched()
        when (direction) {
            Swipe.LEFT, Swipe.RIGHT -> {
                haptic()
                if (item.kind == Kind.MEDIA && token != null) {
                    runCatching {
                        val controls = MediaController(context, token).transportControls
                        if (direction == Swipe.LEFT) controls.skipToNext() else controls.skipToPrevious()
                    }
                } else {
                    cb.dismiss()
                }
            }
            Swipe.UP -> if (now.expanded) cb.collapse() else cb.hide()
            Swipe.DOWN -> cb.expand()
            Swipe.NONE -> Unit
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = alignment) {
        // Leher cairan antara pil dan gelembung saat memisah atau menyatu.
        if (second != null) {
            Canvas(Modifier.fillMaxSize()) {
                val edge = width.value / 2f
                val gap = bubbleCenter() - side / 2f - edge
                val reach = side * 0.23f
                if (split.value > 0.02f && gap < reach && alpha.value > 0.5f) {
                    val strength = (1f - gap / reach).coerceIn(0f, 1f)
                    val mid = size.width / 2f + offsetX
                    val cy = top.value + side / 2f
                    val half = side / 2f * 0.92f
                    val pinch = cy - 2f * half * strength + half
                    val from = mid + edge - side / 2f
                    val to = mid + bubbleCenter()
                    val waist = mid + edge + gap / 2f
                    val neck = Path().apply {
                        moveTo(from, cy - half)
                        quadraticTo(waist, pinch, to, cy - half)
                        lineTo(to, cy + half)
                        quadraticTo(waist, 2f * cy - pinch, from, cy + half)
                        close()
                    }
                    drawPath(neck, Color.Black)
                }
            }
        }
        Box(
            Modifier
                // Ukuran animasi dibaca di fase layout, jadi tidak memicu rekomposisi tiap frame.
                .layout { measurable, _ ->
                    val w = width.value.roundToInt().coerceAtLeast(1)
                    val h = height.value.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { placeable.place(0, 0) }
                }
                .graphicsLayer {
                    this.alpha = alpha.value
                    translationX = offsetX + drag.value.x
                    translationY = top.value + drag.value.y.coerceAtLeast(0f)
                    scaleX = press
                    scaleY = press
                }
                .islandSkin(model.settings, accent) { corner.value }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = { haptic(); cb.onTap() },
                        onLongPress = { haptic(); cb.expand() },
                    )
                }
                .pointerInput(Unit) {
                    var total = Offset.Zero
                    fun back() = scope.launch { drag.animateTo(Offset.Zero, spring(0.55f, 500f)) }
                    detectDragGestures(
                        onDragStart = { total = Offset.Zero },
                        onDrag = { change, amount ->
                            change.consume()
                            total += amount
                            scope.launch { drag.snapTo(Offset(total.x * 0.3f, total.y * 0.15f)) }
                        },
                        onDragEnd = {
                            swipe(classifySwipe(total.x, total.y, 40.dp.toPx(), 18.dp.toPx()))
                            back()
                        },
                        onDragCancel = { back() },
                    )
                },
        ) {
            val target = shown
            val item = target.item
            if (item != null && (model.visible || drawn)) {
                val soften = Build.VERSION.SDK_INT >= 31 && target.tier != Tier.C
                val size = with(density) { target.width.toDp() to target.height.toDp() }
                // Isi diukur pada ukuran tujuan lalu disingkap oleh bentuk yang membesar.
                Box(
                    Modifier
                        .graphicsLayer {
                            val v = reveal.value.coerceIn(0f, 1f)
                            this.alpha = v
                            scaleX = 0.88f + 0.12f * v
                            scaleY = 0.88f + 0.12f * v
                            val r = if (soften) (1f - v) * 10.dp.toPx() else 0f
                            renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
                        }
                        .wrapContentSize(Alignment.TopCenter, unbounded = true)
                        .requiredSize(size.first, size.second),
                ) {
                    key(item.key, target.expanded) {
                        IslandBody(item, target.expanded, target.layout, target.settings, cb)
                    }
                }
            }
        }

        val extra = second
        if (extra != null) {
            val sideDp = with(density) { side.toDp() }
            Box(
                Modifier
                    .size(sideDp)
                    .graphicsLayer {
                        translationX = offsetX + bubbleCenter()
                        translationY = top.value
                        this.alpha = if (split.value > 0.02f) alpha.value else 0f
                    }
                    .bounceClick {
                        haptic()
                        val intent = extra.contentIntent
                        if (intent != null) com.kaiisenn.motionfluid.sendPending(context, intent) else cb.expand()
                    }
                    .islandSurface(model.settings, accentFor(extra, model.settings), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.graphicsLayer { this.alpha = ((split.value - 0.4f) / 0.6f).coerceIn(0f, 1f) }) {
                    BubbleIcon(extra, sideDp * 0.62f, accentFor(extra, model.settings))
                }
            }
        }
    }
}
