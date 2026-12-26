package com.kaiisenn.motionfluid.ui

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.kaiisenn.motionfluid.Align
import com.kaiisenn.motionfluid.AppSettings
import com.kaiisenn.motionfluid.DEFAULT_ACCENT
import com.kaiisenn.motionfluid.Glyph
import com.kaiisenn.motionfluid.IslandAction
import com.kaiisenn.motionfluid.IslandItem
import com.kaiisenn.motionfluid.IslandLayout
import com.kaiisenn.motionfluid.IslandStyle
import com.kaiisenn.motionfluid.Kind
import com.kaiisenn.motionfluid.LyricLine
import com.kaiisenn.motionfluid.LyricsRepo
import com.kaiisenn.motionfluid.Swipe
import com.kaiisenn.motionfluid.Tier
import com.kaiisenn.motionfluid.UiModel
import com.kaiisenn.motionfluid.classifySwipe
import com.kaiisenn.motionfluid.formatClock
import com.kaiisenn.motionfluid.lineAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
}

private val quickReplies = listOf("Oke", "Siap", "Otw", "Nanti ya")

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

    val width = remember { Animatable(model.layout.thickness.toFloat()) }
    val height = remember { Animatable(model.layout.thickness.toFloat()) }
    val alpha = remember { Animatable(0f) }
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val bubble = remember { Animatable(0f) }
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
        coroutineScope {
            val motion = model.settings.motion
            val speed = model.settings.speed
            val growing = model.width >= width.value
            val spec: AnimationSpec<Float> = if (model.tier == Tier.C) {
                tween(200)
            } else {
                // Saat mengecil jangan terlalu memantul supaya pil tidak lebih kecil dari kamera.
                spring(if (growing) motion.damping else maxOf(motion.damping, 0.9f), motion.stiffness * speed * speed)
            }
            // Tinggi sedikit menyusul lebar supaya perubahan bentuknya terasa cair.
            val follow: AnimationSpec<Float> = if (model.tier == Tier.C) {
                tween(200)
            } else {
                spring(if (growing) motion.damping else maxOf(motion.damping, 0.9f), motion.stiffness * speed * speed * 0.8f)
            }
            val radius = if (model.expanded) with(density) { model.settings.corner.dp.toPx() } else model.layout.thickness / 2f
            launch { width.animateTo(model.width.toFloat(), spec) }
            launch { height.animateTo(model.height.toFloat(), follow) }
            launch { corner.animateTo(radius, spring(1f, motion.stiffness * speed * speed)) }
            // Saat tersembunyi (misalnya rotasi) langsung pindah, tidak meluncur.
            launch { if (alpha.value < 0.05f) top.snapTo(model.top.toFloat()) else top.animateTo(model.top.toFloat(), follow) }
            launch { alpha.animateTo(if (model.visible) 1f else 0f, tween(110)) }
            launch { bubble.animateTo(if (model.bubble != null) 1f else 0f, spring(0.6f, 380f)) }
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
    val accent = accentFor(model.item, model.settings)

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
            if (model.visible || drawn) {
                AnimatedContent(
                    targetState = model,
                    contentKey = { "${it.item?.key}|${it.expanded}" },
                    transitionSpec = {
                        (fadeIn(tween(220, delayMillis = 60)) + scaleIn(spring(0.7f, 400f), initialScale = 0.86f) togetherWith
                            fadeOut(tween(90))) using SizeTransform(clip = false)
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "content",
                ) { target ->
                    // Isi mengabur selagi berganti, mirip morph island iOS.
                    val soften = Build.VERSION.SDK_INT >= 31 && target.tier != Tier.C
                    val blur by transition.animateFloat(transitionSpec = { tween(240) }, label = "blur") {
                        if (it == EnterExitState.Visible) 0f else 1f
                    }
                    val item = target.item
                    if (item != null) {
                        val size = with(density) { target.width.toDp() to target.height.toDp() }
                        // Isi diukur pada ukuran tujuan lalu disingkap oleh bentuk yang membesar.
                        Box(
                            Modifier
                                .graphicsLayer {
                                    val r = if (soften) blur * 9.dp.toPx() else 0f
                                    renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
                                }
                                .wrapContentSize(Alignment.TopCenter, unbounded = true)
                                .requiredSize(size.first, size.second),
                        ) {
                            IslandBody(item, target.expanded, target.layout, target.settings, cb)
                        }
                    }
                }
            }
        }

        val second = model.bubble
        if (second != null) {
            val side = with(density) { model.layout.thickness.toDp() }
            Box(
                Modifier
                    .size(side)
                    .graphicsLayer {
                        translationX = offsetX + width.value / 2f + model.layout.thickness * 0.75f
                        translationY = top.value
                        scaleX = bubble.value
                        scaleY = bubble.value
                        this.alpha = alpha.value * bubble.value.coerceIn(0f, 1f)
                    }
                    .bounceClick {
                        haptic()
                        val intent = second.contentIntent
                        if (intent != null) com.kaiisenn.motionfluid.sendPending(context, intent) else cb.expand()
                    }
                    .islandSurface(model.settings, accentFor(second, model.settings), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Leading(second, side * 0.62f, accentFor(second, model.settings))
            }
        }
    }
}

/** Isi island. Dipakai juga oleh pratinjau di dalam aplikasi. */
@Composable
fun IslandBody(item: IslandItem, expanded: Boolean, layout: IslandLayout, settings: AppSettings, callbacks: IslandCallbacks) {
    val accent = accentFor(item, settings)
    if (expanded) Expanded(item, layout, settings, accent, callbacks) else Compact(item, layout, accent)
}

@Composable
private fun rememberNow(active: Boolean): Long {
    val now by produceState(SystemClock.elapsedRealtime(), active) {
        value = SystemClock.elapsedRealtime()
        while (active) {
            delay(200)
            value = SystemClock.elapsedRealtime()
        }
    }
    return now
}

private fun clockText(item: IslandItem, now: Long): String? {
    val frozen = item.frozenMs
    val base = item.chronoBase
    return when {
        frozen != null -> formatClock(frozen)
        base == null -> null
        item.chronoDown -> formatClock((base - now + 999).coerceAtLeast(0))
        else -> formatClock(now - base)
    }
}

@Composable
private fun Label(text: String, color: Color = Color.White, size: Int = 12, weight: FontWeight = FontWeight.Medium, modifier: Modifier = Modifier, lines: Int = 1) {
    Text(text, modifier, color = color, fontSize = size.sp, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis, softWrap = lines > 1)
}

@Composable
private fun Leading(item: IslandItem, size: Dp, accent: Color) {
    val bitmap = item.icon
    if (bitmap != null) {
        val image = remember(bitmap) { bitmap.asImageBitmap() }
        val shape = if (item.kind == Kind.MEDIA) RoundedCornerShape(size * 0.28f) else CircleShape
        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(shape))
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            val glyph = item.glyph ?: when (item.kind) {
                Kind.MEDIA -> Glyph.MUSIC
                Kind.PROGRESS -> Glyph.DOWNLOAD
                Kind.IDLE -> null
                else -> Glyph.BELL
            }
            if (glyph != null) GlyphIcon(glyph, accent, Modifier.size(size * 0.82f))
        }
    }
}

@Composable
private fun Equalizer(playing: Boolean, color: Color, modifier: Modifier) {
    if (!playing) {
        Canvas(modifier) { bars(color) { 0.25f } }
        return
    }
    val transition = rememberInfiniteTransition(label = "eq")
    val values = listOf(310, 470, 380, 530).map { duration ->
        transition.animateFloat(0.2f, 1f, infiniteRepeatable(tween(duration, easing = LinearEasing), RepeatMode.Reverse), label = "bar")
    }
    Canvas(modifier) { bars(color) { values[it].value } }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.bars(color: Color, level: (Int) -> Float) {
    val w = size.width / 7f
    for (i in 0..3) {
        val h = size.height * level(i)
        drawRoundRect(color, Offset(i * 2 * w, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
    }
}

@Composable
private fun Ring(fraction: Float, color: Color, size: Dp) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), spring(1f, 120f), label = "ring")
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        val inset = stroke.width / 2
        val arc = Size(this.size.width - stroke.width, this.size.height - stroke.width)
        drawArc(Color(0x33FFFFFF), 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
        drawArc(color, -90f, 360f * animated, false, Offset(inset, inset), arc, style = stroke)
    }
}

@Composable
private fun Trailing(item: IslandItem, accent: Color, size: Dp) {
    val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
    val time = clockText(item, now)
    val progress = item.progress
    when {
        item.kind == Kind.IDLE -> Unit
        item.kind == Kind.MEDIA -> Equalizer(item.playing, accent, Modifier.size(size * 0.8f, size * 0.7f))
        item.kind == Kind.CHARGING || item.kind == Kind.SYSTEM -> Label(item.text, accent, 12)
        time != null -> Label(time, accent, 12, FontWeight.SemiBold)
        progress != null -> Ring(progress, accent, size * 0.8f)
        else -> Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
    }
}

@Composable
private fun Compact(item: IslandItem, layout: IslandLayout, accent: Color) {
    val density = LocalDensity.current
    val gap = with(density) { layout.gap.toDp() }
    val icon = with(density) { (layout.thickness * 0.66f).toDp() }
    if (layout.vertical) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Leading(item, icon, accent)
            if (item.kind != Kind.IDLE) Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
        }
        return
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        when (layout.align) {
            Align.CENTER -> {
                Leading(item, icon, accent)
                Spacer(Modifier.weight(1f))
                Trailing(item, accent, icon)
            }
            Align.START -> {
                Spacer(Modifier.width(gap + 4.dp))
                Leading(item, icon, accent)
                Label(item.title, modifier = Modifier.padding(start = 6.dp).weight(1f))
                Trailing(item, accent, icon)
            }
            Align.END -> {
                Leading(item, icon, accent)
                Label(item.title, modifier = Modifier.padding(start = 6.dp).weight(1f))
                Trailing(item, accent, icon)
                Spacer(Modifier.width(gap + 4.dp))
            }
        }
    }
}

@Composable
private fun Expanded(item: IslandItem, layout: IslandLayout, settings: AppSettings, accent: Color, cb: IslandCallbacks) {
    val top = with(LocalDensity.current) { if (layout.vertical) 12.dp else layout.thickness.toDp() }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = top, bottom = 10.dp)) {
        if (item.kind == Kind.IDLE) {
            IdleCard(settings, accent, cb)
            return@Column
        }
        val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
        val time = clockText(item, now)
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Leading(item, 46.dp, accent)
            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                Label(item.title, size = 14, weight = FontWeight.SemiBold)
                val detail = item.text.ifBlank { if (item.kind == Kind.TIMER) "Berjalan" else "" }
                if (detail.isNotBlank()) Label(detail, Muted, 12, FontWeight.Normal, lines = 2)
            }
            when {
                time != null -> Label(time, accent, 26, FontWeight.SemiBold)
                item.kind == Kind.MEDIA -> Equalizer(item.playing, accent, Modifier.size(22.dp, 20.dp))
                item.level != null -> Box(contentAlignment = Alignment.Center) {
                    Ring(item.level / 100f, accent, 44.dp)
                    Label("${item.level}", size = 13)
                }
                item.progress != null -> Label("${(item.progress * 100).toInt()}%", accent, 16)
            }
        }
        if (item.kind == Kind.MEDIA) {
            MediaPanel(item, settings, accent, cb)
            return@Column
        }
        val progress = item.progress
        if (progress != null) {
            val animated by animateFloatAsState(progress, spring(1f, 100f), label = "progress")
            Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp)) {
                drawRoundRect(Color(0x33FFFFFF), cornerRadius = CornerRadius(size.height / 2))
                drawRoundRect(accent, size = Size(size.width * animated, size.height), cornerRadius = CornerRadius(size.height / 2))
            }
        }
        if (item.actions.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            ActionRow(item, settings, cb)
        }
    }
}

@Composable
private fun Chip(label: String, modifier: Modifier, color: Color = Color(0x2EFFFFFF), onClick: () -> Unit) {
    Box(
        modifier.height(36.dp).bounceClick(onClick = onClick).clip(CircleShape).background(color)
            .border(1.dp, Color(0x2EFFFFFF), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Label(label, modifier = Modifier.padding(horizontal = 6.dp)) }
}

@Composable
private fun ActionRow(item: IslandItem, settings: AppSettings, cb: IslandCallbacks) {
    var replying by remember(item.key) { mutableStateOf<IslandAction?>(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val reply = replying
        if (reply != null) {
            quickReplies.forEach { text ->
                Chip(text, Modifier.weight(1f), Color(0x552F8CFF)) {
                    reply.run(text)
                    replying = null
                    cb.collapse()
                }
            }
            Chip("✕", Modifier.width(36.dp)) { replying = null; cb.touched() }
        } else {
            item.actions.filter { !it.reply || settings.quickReply }.forEach { action ->
                val color = when (action.label) {
                    "Jawab" -> Color(0xFF1FA855)
                    "Tolak", "Akhiri" -> Color(0xFFD93A3A)
                    else -> Color(0x2EFFFFFF)
                }
                Chip(action.label, Modifier.weight(1f), color) {
                    cb.touched()
                    if (action.reply) replying = action else action.run(null)
                }
            }
        }
    }
}

private fun positionOf(state: PlaybackState?): Long {
    if (state == null) return 0
    var position = state.position
    if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
        position += ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
    }
    return position.coerceAtLeast(0)
}

@Composable
private fun MediaPanel(item: IslandItem, settings: AppSettings, accent: Color, cb: IslandCallbacks) {
    val context = LocalContext.current
    val controller = remember(item.mediaToken) {
        item.mediaToken?.let { token -> runCatching { MediaController(context, token) }.getOrNull() }
    }
    var meta by remember(controller) { mutableStateOf(controller?.metadata) }
    DisposableEffect(controller) {
        val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                meta = metadata
            }
        }
        controller?.registerCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { controller?.unregisterCallback(callback) }
    }
    val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val position by produceState(0L, controller) {
        while (controller != null) {
            value = positionOf(controller.playbackState)
            delay(250)
        }
    }
    val playing by produceState(item.playing, controller, item.playing) {
        value = item.playing
        while (controller != null) {
            delay(250)
            value = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        }
    }
    var scrub by remember(item.title) { mutableStateOf<Float?>(null) }
    val fraction = scrub ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    if (settings.lyrics) {
        val lines by produceState<List<LyricLine>?>(null, item.title, item.text, duration) {
            value = null
            if (controller == null) return@produceState
            value = withContext(Dispatchers.IO) { LyricsRepo.fetch(item.title, item.text, duration) }
        }
        val found = lines
        val text = when {
            controller == null -> "Lirik muncul saat musik diputar"
            found == null -> "Mencari lirik…"
            found.isEmpty() -> "Lirik tidak ditemukan"
            else -> found.getOrNull(lineAt(found, position))?.text?.ifBlank { "♪" } ?: "♪"
        }
        AnimatedContent(
            targetState = text,
            transitionSpec = {
                (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
            },
            modifier = Modifier.fillMaxWidth().height(26.dp),
            label = "lyrics",
        ) { line ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Label(line, accent, 13, FontWeight.SemiBold)
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(formatClock((fraction * duration).toLong()), Muted, 10)
        GlassSlider(
            value = fraction,
            onChange = { scrub = it; cb.touched() },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            accent = accent,
            onDone = {
                val target = scrub
                if (target != null && duration > 0) controller?.transportControls?.seekTo((target * duration).toLong())
                scrub = null
            },
        )
        Label(formatClock(duration), Muted, 10)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        @Composable
        fun button(glyph: Glyph, size: Dp, onClick: () -> Unit) {
            Box(Modifier.size(52.dp, 40.dp).bounceClick { cb.touched(); onClick() }, contentAlignment = Alignment.Center) {
                GlyphIcon(glyph, Color.White, Modifier.size(size))
            }
        }
        button(Glyph.PREV, 22.dp) { controller?.transportControls?.skipToPrevious() }
        button(if (playing) Glyph.PAUSE else Glyph.PLAY, 28.dp) {
            val controls = controller?.transportControls
            if (playing) controls?.pause() else controls?.play()
        }
        button(Glyph.NEXT, 22.dp) { controller?.transportControls?.skipToNext() }
    }
}

@Composable
private fun IdleCard(settings: AppSettings, accent: Color, cb: IslandCallbacks) {
    val context = LocalContext.current
    val date by produceState(Date()) {
        while (true) {
            value = Date()
            delay(1_000)
        }
    }
    val indonesia = remember { Locale("id", "ID") }
    val battery = remember(date.time / 30_000) {
        context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(SimpleDateFormat("HH:mm", indonesia).format(date), size = 32, weight = FontWeight.SemiBold)
        Label(SimpleDateFormat("EEEE, d MMM", indonesia).format(date), Muted, 12, modifier = Modifier.padding(start = 10.dp).weight(1f))
        Box(contentAlignment = Alignment.Center) {
            Ring(battery / 100f, accent, 42.dp)
            Label("$battery", size = 12)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 5, 15).forEach { minutes -> Chip("$minutes mnt", Modifier.weight(1f)) { cb.startTimer(minutes) } }
        listOf<Pair<Glyph, () -> Unit>>(Glyph.STOPWATCH to { cb.startStopwatch() }, Glyph.TORCH to { cb.torchOn() })
            .forEach { (glyph, action) ->
                Box(
                    Modifier.weight(1f).height(36.dp).bounceClick(onClick = action).clip(CircleShape).background(Color(0x2EFFFFFF)),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(glyph, accent, Modifier.size(18.dp)) }
            }
    }
    if (settings.pinned.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            settings.pinned.sorted().take(5).forEach { app ->
                AppIcon(app, 40.dp, Modifier.bounceClick { cb.launchApp(app) })
            }
        }
    }
}

@Composable
fun AppIcon(packageName: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val image = remember(packageName) {
        runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
    if (image != null) {
        Image(image, contentDescription = null, modifier = modifier.size(size))
    } else {
        Box(modifier.size(size).clip(CircleShape).background(Color(0x33FFFFFF)))
    }
}
