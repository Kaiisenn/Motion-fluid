package com.kaiisenn.motionfluid.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Animasi masuk: tetes jatuh, melebar jadi island, lalu membuka aplikasi. Ketuk untuk melewati. */
@Composable
fun Splash(onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val drop = remember { Animatable(0f) }
    val morph = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    val ripple = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        drop.animateTo(1f, spring(0.62f, 220f))
        launch { ripple.animateTo(1f, tween(900)) }
        morph.animateTo(1f, spring(0.66f, 260f))
        words.animateTo(1f, tween(320))
        delay(450)
        exit.animateTo(1f, tween(360))
        done()
    }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                alpha = 1f - exit.value
                scaleX = 1f + exit.value * 0.18f
                scaleY = 1f + exit.value * 0.18f
            }
            .background(Ink)
            .pointerInput(Unit) { detectTapGestures { done() } },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val t = ripple.value
            if (t > 0f && t < 1f) {
                for (i in 0..2) {
                    val radius = size.width * (0.15f + t * (0.5f + i * 0.18f))
                    drawCircle(Accent.copy(alpha = (1f - t) * 0.5f), radius, center, style = Stroke(2.dp.toPx()))
                }
            }
            val glow = size.width * 0.7f * morph.value.coerceAtLeast(0.01f)
            drawCircle(Brush.radialGradient(listOf(Color(0x666C5CE7), Color.Transparent), Offset(center.x, center.y), glow), glow, center)
        }
        val shape = RoundedCornerShape(50)
        Box(
            Modifier
                .graphicsLayer { translationY = (drop.value - 1f) * 420.dp.toPx() }
                .layout { measurable, _ ->
                    val w = (34.dp.toPx() + 246.dp.toPx() * morph.value).roundToInt().coerceAtLeast(1)
                    val h = (34.dp.toPx() + 62.dp.toPx() * morph.value).roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { placeable.place(0, 0) }
                }
                .clip(shape)
                .background(Color.Black)
                .border(1.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color.Transparent, Accent)), shape),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.size(240.dp, 60.dp).graphicsLayer {
                    alpha = words.value
                    translationY = (1f - words.value) * 14.dp.toPx()
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Motion Fluid", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("island yang hidup", color = Muted, fontSize = 12.sp)
            }
        }
    }
}
