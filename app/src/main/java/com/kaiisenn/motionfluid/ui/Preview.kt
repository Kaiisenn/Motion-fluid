package com.kaiisenn.motionfluid.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kaiisenn.motionfluid.Align
import com.kaiisenn.motionfluid.AppSettings
import com.kaiisenn.motionfluid.Glyph
import com.kaiisenn.motionfluid.IslandAction
import com.kaiisenn.motionfluid.IslandItem
import com.kaiisenn.motionfluid.IslandLayout
import com.kaiisenn.motionfluid.Kind
import com.kaiisenn.motionfluid.expandedContentDp

private object NoCallbacks : IslandCallbacks {
    override fun onTap() = Unit
    override fun expand() = Unit
    override fun collapse() = Unit
    override fun dismiss() = Unit
    override fun hide() = Unit
    override fun touched() = Unit
    override fun startTimer(minutes: Int) = Unit
    override fun startStopwatch() = Unit
    override fun torchOn() = Unit
    override fun launchApp(packageName: String) = Unit
    override fun openOutput(packageName: String) = Unit
}

val previewScenes = listOf("Musik", "Telepon", "Daya")

private fun sceneItem(scene: Int) = when (scene) {
    0 -> IslandItem("p-music", "Lagu Contoh", "Motion Fluid", 4, ongoing = true, kind = Kind.MEDIA, playing = true, accent = 0xFFFF8FB8.toInt())
    1 -> IslandItem(
        "p-call", "Ibu", "Panggilan masuk", 7, ongoing = true, kind = Kind.CALL, glyph = Glyph.PHONE, accent = 0xFF5CF27A.toInt(),
        actions = listOf(IslandAction("Tolak") {}, IslandAction("Jawab") {}),
    )
    else -> IslandItem("p-charge", "Mengisi daya", "76%", 1, ongoing = false, kind = Kind.CHARGING, glyph = Glyph.BOLT, level = 76, accent = 0xFF5CF27A.toInt())
}

/** Island tiruan di dalam aplikasi: tampilannya sama persis dengan yang asli. */
@Composable
fun IslandPreview(settings: AppSettings, scene: Int, open: Boolean, onToggle: () -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.TopCenter) {
        val item = sceneItem(scene)
        val full = minOf(maxWidth, 340.dp)
        val pill = 34.dp
        val tall = pill + expandedContentDp(item.kind, item.actions.isNotEmpty(), settings.lyrics, false).dp
        val compact = if (item.kind == Kind.CHARGING) 210.dp else 180.dp
        val spec = spring<androidx.compose.ui.unit.Dp>(settings.motion.damping, settings.motion.stiffness * settings.speed * settings.speed)
        val width by animateDpAsState(if (open) full else compact, spec, label = "w")
        val height by animateDpAsState(if (open) tall else pill, spec, label = "h")
        val corner by animateDpAsState(if (open) settings.corner.dp else 17.dp, spring(0.85f, 400f), label = "r")
        val layout = with(density) {
            IslandLayout(Align.CENTER, 0, 0, compact.roundToPx(), pill.roundToPx(), full.roundToPx(), tall.roundToPx(), 26.dp.roundToPx(), false, pill.roundToPx())
        }
        Box(
            Modifier.size(width.coerceAtLeast(1.dp), height.coerceAtLeast(1.dp))
                .bounceClick(onClick = onToggle)
                .islandSurface(settings, accentFor(item, settings), RoundedCornerShape(corner.coerceAtLeast(0.dp))),
        ) {
            AnimatedContent(
                targetState = scene to open,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.85f)) togetherWith fadeOut() },
                modifier = Modifier.fillMaxSize(),
                label = "preview",
            ) { (s, isOpen) ->
                Box(
                    Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true)
                        .requiredSize(if (isOpen) full else compact, if (isOpen) tall else pill),
                ) {
                    IslandBody(sceneItem(s), isOpen, layout, settings, NoCallbacks)
                }
            }
        }
    }
}
