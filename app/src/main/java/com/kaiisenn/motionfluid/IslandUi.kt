package com.kaiisenn.motionfluid

import android.media.session.MediaController
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val Accent = Color(0xFF7FE7FF)
private val Muted = Color(0xFFB8BCC8)

private fun sizeSpec(tier: Tier, expanding: Boolean): AnimationSpec<Float> =
    if (tier == Tier.C) tween(200) else spring(dampingRatio = if (expanding) 0.8f else 1f, stiffness = 380f)

@Composable
fun Island(
    models: StateFlow<UiModel?>,
    onTap: () -> Unit,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onDismiss: () -> Unit,
    onSettled: (UiModel) -> Unit,
) {
    val state by models.collectAsState()
    val model = state ?: return

    val width = remember { Animatable(model.layout.thickness.toFloat()) }
    val height = remember { Animatable(model.layout.thickness.toFloat()) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(model) {
        coroutineScope {
            val expanding = model.width >= width.value
            launch { width.animateTo(model.width.toFloat(), sizeSpec(model.tier, expanding)) }
            launch { height.animateTo(model.height.toFloat(), sizeSpec(model.tier, expanding)) }
            launch {
                alpha.animateTo(
                    if (model.visible) 1f else 0f,
                    tween(90, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                )
            }
        }
        onSettled(model)
    }

    val tap by rememberUpdatedState(onTap)
    val expand by rememberUpdatedState(onExpand)
    val collapse by rememberUpdatedState(onCollapse)
    val dismiss by rememberUpdatedState(onDismiss)

    val alignment = when (model.layout.align) {
        Align.START -> Alignment.TopStart
        Align.CENTER -> Alignment.TopCenter
        Align.END -> Alignment.TopEnd
    }
    val density = LocalDensity.current
    val corner = with(density) { (model.layout.thickness / 2f).toDp() }.let { if (model.expanded) 28.dp else it }
    val shape = RoundedCornerShape(corner)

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
                .graphicsLayer { this.alpha = alpha.value }
                .clip(shape)
                // Hampir hitam supaya menyatu dengan lubang kamera.
                .background(Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xF2000000), Color(0xEB12141C))))
                .border(
                    0.8.dp,
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color(0x33FFFFFF), Color(0x667FE7FF)),
                        start = Offset.Zero,
                        end = Offset.Infinite,
                    ),
                    shape,
                )
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { expand() }) }
                .pointerInput(Unit) {
                    var total = Offset.Zero
                    detectDragGestures(
                        onDragStart = { total = Offset.Zero },
                        onDrag = { change, amount -> change.consume(); total += amount },
                        onDragEnd = {
                            val far = 48.dp.toPx()
                            val near = 24.dp.toPx()
                            when {
                                abs(total.x) > far && abs(total.x) > abs(total.y) -> dismiss()
                                total.y < -near -> collapse()
                                total.y > near -> expand()
                            }
                        },
                    )
                },
        ) {
            val item = model.item ?: return@Box
            if (model.expanded) Expanded(item, model.layout) else Compact(item, model.layout)
        }
    }
}

@Composable
private fun Compact(item: IslandItem, layout: IslandLayout) {
    val density = LocalDensity.current
    val gap = with(density) { layout.gap.toDp() }
    val icon = with(density) { (layout.thickness * 0.66f).toDp() }
    if (layout.vertical) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(item, icon)
            Dot(item)
        }
        return
    }
    val label: @Composable () -> Unit = {
        val progress = item.progress
        if (progress != null) {
            Text("${(progress * 100).toInt()}%", color = Accent, fontSize = 12.sp, maxLines = 1)
        } else {
            Dot(item)
        }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        when (layout.align) {
            Align.CENTER -> {
                Icon(item, icon)
                Spacer(Modifier.weight(1f))
                label()
                Spacer(Modifier.width(6.dp))
            }
            Align.START -> {
                Spacer(Modifier.width(gap + 4.dp))
                Icon(item, icon)
                Text(item.title, Modifier.padding(start = 6.dp).weight(1f), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                label()
            }
            Align.END -> {
                Icon(item, icon)
                Text(item.title, Modifier.padding(start = 6.dp).weight(1f), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                label()
                Spacer(Modifier.width(gap + 4.dp))
            }
        }
    }
}

@Composable
private fun Expanded(item: IslandItem, layout: IslandLayout) {
    val top = with(LocalDensity.current) { if (layout.vertical) 12.dp else layout.thickness.toDp() }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = top, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(item, 40.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(item.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.text, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.weight(1f))
        val token = item.mediaToken
        val progress = item.progress
        if (token != null) {
            val context = LocalContext.current
            val controls = remember(token) { MediaController(context, token).transportControls }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                MediaButton("⏮") { controls.skipToPrevious() }
                MediaButton(if (item.playing) "⏸" else "▶") { if (item.playing) controls.pause() else controls.play() }
                MediaButton("⏭") { controls.skipToNext() }
            }
        } else if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), color = Accent)
        }
    }
}

@Composable
private fun MediaButton(label: String, onClick: () -> Unit) {
    Text(label, Modifier.clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 4.dp), color = Color.White, fontSize = 20.sp)
}

@Composable
private fun Icon(item: IslandItem, size: Dp) {
    val bitmap = item.icon
    if (bitmap != null) {
        val image = remember(bitmap) { bitmap.asImageBitmap() }
        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(Accent))
    }
}

@Composable
private fun Dot(item: IslandItem) {
    Box(Modifier.size(width = 8.dp, height = 8.dp).clip(CircleShape).background(if (item.ongoing) Color(0xFF6DFF9E) else Accent))
}
