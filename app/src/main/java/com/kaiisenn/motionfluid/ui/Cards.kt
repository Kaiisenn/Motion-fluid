package com.kaiisenn.motionfluid.ui

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.kaiisenn.motionfluid.Align
import com.kaiisenn.motionfluid.AppSettings
import com.kaiisenn.motionfluid.Glyph
import com.kaiisenn.motionfluid.IslandAction
import com.kaiisenn.motionfluid.IslandItem
import com.kaiisenn.motionfluid.IslandLayout
import com.kaiisenn.motionfluid.Kind
import com.kaiisenn.motionfluid.LyricLine
import com.kaiisenn.motionfluid.LyricsRepo
import com.kaiisenn.motionfluid.Scene
import com.kaiisenn.motionfluid.formatClock
import com.kaiisenn.motionfluid.isAnswerLabel
import com.kaiisenn.motionfluid.isEndLabel
import com.kaiisenn.motionfluid.lineAt
import com.kaiisenn.motionfluid.navDistance
import com.kaiisenn.motionfluid.navTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val quickReplies = listOf("Oke", "Siap", "Otw", "Nanti ya")

private val Red = Color(0xFFFF453A)
private val Green = Color(0xFF34C759)
private val Orange = Color(0xFFFF9F0A)
private val Blue = Color(0xFF6FC3FF)
private val Purple = Color(0xFF8E8CFF)
private val Grey = Color(0x33FFFFFF)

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

/** Sisa timer sebagai pecahan; tanpa durasi penuh cincinnya dianggap utuh. */
private fun remaining(item: IslandItem, now: Long): Float {
    val total = item.totalMs ?: return 1f
    val left = item.frozenMs ?: item.chronoBase?.let { it - now } ?: return 1f
    return if (total <= 0) 1f else (left.toFloat() / total).coerceIn(0f, 1f)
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

/** Isi pil di bagian kiri. */
@Composable
private fun CompactStart(item: IslandItem, accent: Color, size: Dp) {
    val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
    when {
        item.scene == Scene.SCREEN_RECORD -> RecordDot(size * 0.45f)
        item.scene == Scene.VOICE -> Wave(item.frozenMs == null, listOf(Red), 11, Modifier.size(size * 1.9f, size * 0.7f))
        item.scene == Scene.SILENT -> SwingBell(muted = true, height = size * 0.9f)
        item.scene == Scene.RING -> SwingBell(muted = false, height = size)
        item.scene == Scene.LOW_BATTERY -> Label("Baterai lemah", size = 12)
        item.scene == Scene.CARD -> PayCard(size * 1.1f, animate = false)
        item.scene == Scene.PRIVACY -> Unit
        item.kind == Kind.CHARGING -> Label(item.title, size = 12)
        item.kind == Kind.CALL && item.actions.none { isAnswerLabel(it.label) } -> Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.PHONE, Green, Modifier.size(size * 0.65f))
            val time = clockText(item, now)
            if (time != null) {
                Spacer(Modifier.width(4.dp))
                RollingText(time, Green, 13)
            }
        }
        item.kind == Kind.TIMER -> TimerRing(remaining(item, now), Orange, Modifier.size(size * 0.82f))
        item.kind == Kind.NAVIGATION && item.icon == null -> GlyphIcon(turnGlyph(item), Blue, Modifier.size(size * 0.9f))
        item.kind == Kind.MEDIA -> FlipOnChange(item.title) { Leading(item, size, accent) }
        else -> Leading(item, size, accent)
    }
}

/** Isi pil di bagian kanan. */
@Composable
private fun CompactEnd(item: IslandItem, accent: Color, size: Dp) {
    val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
    val time = clockText(item, now)
    val progress = item.progress
    val level = item.level
    when {
        item.kind == Kind.IDLE || item.scene == Scene.SCREEN_RECORD -> Unit
        item.scene == Scene.VOICE -> RollingText(time ?: "0:00", Red, 13)
        item.scene == Scene.SILENT -> Label("Senyap", Red, 12)
        item.scene == Scene.RING -> Label("Dering", Color.White, 12)
        item.scene == Scene.DND -> Label(item.text, Purple, 12)
        item.scene == Scene.CARD -> GlyphIcon(Glyph.CHECK, Color.White, Modifier.size(size * 0.7f))
        item.scene == Scene.PRIVACY -> Row(verticalAlignment = Alignment.CenterVertically) {
            item.glyph?.let { GlyphIcon(it, accent, Modifier.size(size * 0.7f)) }
        }
        item.scene == Scene.ACCESSORY -> Label(item.text, accent, 12)
        level != null && (item.kind == Kind.CHARGING || item.scene == Scene.LOW_BATTERY) -> Row(verticalAlignment = Alignment.CenterVertically) {
            val color = if (item.scene == Scene.LOW_BATTERY) Red else Green
            RollingText("$level%", color, 12)
            Spacer(Modifier.width(5.dp))
            BatteryIcon(level, color, Modifier.size(24.dp, 12.dp))
        }
        item.kind == Kind.SYSTEM -> Label(item.text, accent, 12)
        item.kind == Kind.MEDIA -> Wave(item.playing, listOf(accent), 6, Modifier.size(size * 0.9f, size * 0.7f))
        item.kind == Kind.CALL -> Wave(true, listOf(Green, Color.White, Orange), 12, Modifier.size(size * 1.9f, size * 0.65f))
        item.kind == Kind.NAVIGATION -> {
            val distance = navDistance("${item.title} ${item.text}")
            if (distance != null) RollingText(distance, Blue, 13) else Label(item.title, Blue, 11, modifier = Modifier.width(56.dp))
        }
        time != null -> RollingText(time, if (item.kind == Kind.TIMER) Orange else accent, 13)
        progress != null -> Ring(progress, Blue, size * 0.8f)
        else -> Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
    }
}

private fun turnGlyph(item: IslandItem) = when (navTurn("${item.title} ${item.text}")) {
    -1 -> Glyph.TURN_LEFT
    1 -> Glyph.TURN_RIGHT
    else -> Glyph.STRAIGHT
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
            val level = item.level
            if (level != null) {
                Label("$level", accent, 10)
            } else if (item.kind != Kind.IDLE) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
            }
        }
        return
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        when (layout.align) {
            Align.CENTER -> {
                CompactStart(item, accent, icon)
                Spacer(Modifier.weight(1f))
                CompactEnd(item, accent, icon)
            }
            Align.START -> {
                Spacer(Modifier.width(gap + 4.dp))
                Leading(item, icon, accent)
                Label(item.title, modifier = Modifier.padding(start = 6.dp).weight(1f))
                CompactEnd(item, accent, icon)
            }
            Align.END -> {
                Leading(item, icon, accent)
                Label(item.title, modifier = Modifier.padding(start = 6.dp).weight(1f))
                CompactEnd(item, accent, icon)
                Spacer(Modifier.width(gap + 4.dp))
            }
        }
    }
}

@Composable
private fun Expanded(item: IslandItem, layout: IslandLayout, settings: AppSettings, accent: Color, cb: IslandCallbacks) {
    val top = with(LocalDensity.current) { if (layout.vertical) 12.dp else layout.thickness.toDp() }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = top, bottom = 10.dp)) {
        when {
            item.kind == Kind.IDLE -> IdleCard(settings, accent, cb)
            item.scene == Scene.UNLOCK -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { UnlockOrb(60.dp) }
            item.scene == Scene.CARD -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                PayCard(92.dp, animate = true)
            }
            item.scene == Scene.VOICE || item.scene == Scene.SCREEN_RECORD -> RecorderCard(item, cb)
            item.scene == Scene.ACCESSORY || item.scene == Scene.DND -> NoticeCard(item, accent)
            item.kind == Kind.CALL -> CallCard(item, accent, cb)
            item.kind == Kind.TIMER || item.kind == Kind.STOPWATCH -> ClockCard(item, cb)
            item.kind == Kind.NAVIGATION -> NavCard(item, settings, cb)
            else -> DetailCard(item, settings, accent, cb)
        }
    }
}

@Composable
private fun RecorderCard(item: IslandItem, cb: IslandCallbacks) {
    val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
    val time = clockText(item, now) ?: "0:00"
    val stop = item.actions.firstOrNull { isEndLabel(it.label) }
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.scene == Scene.VOICE) {
            Wave(item.frozenMs == null, listOf(Red), 30, Modifier.weight(1f).height(30.dp))
            Spacer(Modifier.width(12.dp))
            RollingText(time, Red, 16)
            Spacer(Modifier.width(12.dp))
        } else {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RecordDot(9.dp)
                    Spacer(Modifier.width(6.dp))
                    RollingText(time, Red, 15)
                }
                Label("Rekam layar", size = 14)
            }
        }
        // Tanpa tombol dari aplikasi perekam, ketukan membuka aplikasinya.
        StopButton { if (stop != null) stop.run(null) else cb.onTap() }
    }
}

@Composable
private fun NoticeCard(item: IslandItem, accent: Color) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.scene == Scene.DND) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.MOON, Purple, Modifier.size(24.dp))
            }
            Label(item.title, size = 15, modifier = Modifier.padding(horizontal = 12.dp).weight(1f))
            Label(item.text, Purple, 15)
        } else {
            GlyphIcon(item.glyph ?: Glyph.HEADPHONES, Color.White, Modifier.size(40.dp))
            Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                Label(item.text, Muted, 12)
                Label(item.title, size = 16, weight = FontWeight.SemiBold)
            }
            Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
        }
    }
}

@Composable
private fun CallCard(item: IslandItem, accent: Color, cb: IslandCallbacks) {
    val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
    val time = clockText(item, now)
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Leading(item, 46.dp, accent)
        Column(Modifier.padding(horizontal = 10.dp).weight(1f)) {
            Label(time ?: item.text.ifBlank { "Panggilan" }, Muted, 11)
            Label(item.title, size = 15, weight = FontWeight.SemiBold)
        }
        if (item.actions.isEmpty()) {
            Wave(true, listOf(Green, Color.White, Orange), 12, Modifier.size(56.dp, 24.dp))
        } else {
            // Tombol merah selalu di kiri tombol hijau.
            item.actions.sortedBy { if (isAnswerLabel(it.label)) 1 else 0 }.take(3).forEach { action ->
                val answer = isAnswerLabel(action.label)
                val end = isEndLabel(action.label)
                val label = action.label.lowercase()
                val glyph = when {
                    answer || end -> Glyph.PHONE
                    "speaker" in label || "pengeras" in label -> Glyph.SPEAKER
                    else -> Glyph.MIC
                }
                Spacer(Modifier.width(8.dp))
                RoundButton(glyph, if (answer) Green else if (end) Red else Grey, turn = if (end) 135f else 0f) {
                    cb.touched()
                    action.run(null)
                }
            }
        }
    }
}

@Composable
private fun ClockCard(item: IslandItem, cb: IslandCallbacks) {
    val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
    val time = clockText(item, now) ?: "0:00"
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        item.actions.take(3).forEach { action ->
            val label = action.label.lowercase()
            val glyph = when {
                "jeda" in label || "pause" in label -> Glyph.PAUSE
                "lanjut" in label || "resume" in label || "mulai" in label -> Glyph.PLAY
                isEndLabel(label) -> Glyph.CLOSE
                label == "oke" || label == "ok" -> Glyph.CHECK
                else -> null
            }
            val press = {
                cb.touched()
                action.run(null)
            }
            if (glyph == null) {
                Chip(action.label, Modifier.width(72.dp), onClick = press)
            } else {
                val main = glyph == Glyph.PAUSE || glyph == Glyph.PLAY
                RoundButton(glyph, if (main) Orange.copy(alpha = 0.3f) else Grey, if (main) Orange else Color.White, onClick = press)
            }
            Spacer(Modifier.width(8.dp))
        }
        Spacer(Modifier.weight(1f))
        Label(if (item.kind == Kind.STOPWATCH) "Stopwatch" else "Timer", Orange, 13, modifier = Modifier.padding(end = 6.dp))
        RollingText(time, Orange, 32, FontWeight.Light)
    }
}

@Composable
private fun NavCard(item: IslandItem, settings: AppSettings, cb: IslandCallbacks) {
    val words = "${item.title} ${item.text}"
    val distance = navDistance(words)
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.icon != null) Leading(item, 46.dp, Color.White) else GlyphIcon(turnGlyph(item), Color.White, Modifier.size(42.dp))
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Label(distance ?: item.title, size = 22, weight = FontWeight.Bold)
            val street = if (distance != null) words.replace(distance, "").trim(' ', '·', '-', ',') else item.text
            Label(street, Muted, 14)
        }
    }
    if (item.actions.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        ActionRow(item, settings, cb)
    }
}

/** Musik, pesan, unduhan, daya, dan sisanya. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.DetailCard(item: IslandItem, settings: AppSettings, accent: Color, cb: IslandCallbacks) {
    val now = rememberNow(item.chronoBase != null && item.frozenMs == null)
    val time = clockText(item, now)
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.kind == Kind.MEDIA) FlipOnChange(item.title) { Leading(item, 46.dp, accent) } else Leading(item, 46.dp, accent)
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Label(item.title, size = 14, weight = FontWeight.SemiBold)
            if (item.text.isNotBlank()) Label(item.text, Muted, 12, FontWeight.Normal, lines = 2)
        }
        val level = item.level
        val progress = item.progress
        when {
            time != null -> RollingText(time, accent, 20)
            item.kind == Kind.MEDIA -> Wave(item.playing, listOf(accent), 7, Modifier.size(26.dp, 20.dp))
            level != null -> Box(contentAlignment = Alignment.Center) {
                Ring(level / 100f, accent, 44.dp)
                Label("$level", size = 13)
            }
            progress != null -> Box(contentAlignment = Alignment.Center) {
                Ring(progress, Blue, 40.dp)
                if (progress >= 1f) GlyphIcon(Glyph.CHECK, Blue, Modifier.size(18.dp)) else Label("${(progress * 100).toInt()}", size = 11)
            }
        }
    }
    if (item.kind == Kind.MEDIA) {
        MediaPanel(item, settings, accent, cb)
        return
    }
    val progress = item.progress
    if (progress != null) {
        val animated by animateFloatAsState(progress, spring(1f, 100f), label = "progress")
        Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp)) {
            drawRoundRect(Color(0x33FFFFFF), cornerRadius = CornerRadius(size.height / 2))
            drawRoundRect(Blue, size = Size(size.width * animated, size.height), cornerRadius = CornerRadius(size.height / 2))
        }
    }
    if (item.actions.isNotEmpty()) {
        Spacer(Modifier.weight(1f))
        ActionRow(item, settings, cb)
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
                Chip(action.label, Modifier.weight(1f)) {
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
    // Tanpa pemutar (demo dan pratinjau) dipakai durasi contoh.
    val duration = if (controller == null) 215_000L else meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val position by produceState(if (controller == null) 80_000L else 0L, controller) {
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
        Label("-" + formatClock(((1f - fraction) * duration).toLong()), Muted, 10)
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
        button(Glyph.SPEAKER, 22.dp) { controller?.let { cb.openOutput(it.packageName) } }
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

/** Gelembung aktivitas kedua. */
@Composable
fun BubbleIcon(item: IslandItem, size: Dp, accent: Color) {
    when (item.kind) {
        Kind.TIMER -> TimerRing(remaining(item, rememberNow(item.frozenMs == null)), Orange, Modifier.size(size))
        else -> Leading(item, size, accent)
    }
}
