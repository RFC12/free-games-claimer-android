package com.rfc12.freegames.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import com.rfc12.freegames.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Visual effects. Values are read while drawing, so they repaint without recomposing the screen.

/** Slow northern lights behind a panel. */
fun Modifier.aurora(a: Color = Palette.Accent, b: Color = Palette.Accent2, c: Color = Palette.Gog): Modifier = composed {
    val t by rememberInfiniteTransition(label = "aurora").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "t")
    drawBehind {
        fun glow(color: Color, x: Float, y: Float, r: Float, alpha: Float) = drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), Offset(size.width * x, size.height * y), size.width * r), size.width * r, Offset(size.width * x, size.height * y))
        glow(a, .15f + .12f * cos(t), .2f + .25f * sin(t), .62f, .34f)
        glow(b, .85f + .12f * sin(t), .75f + .2f * cos(t), .6f, .32f)
        glow(c, .55f + .3f * sin(t + 2f), .1f + .3f * cos(t + 1f), .42f, .2f)
    }
}

/** A band of light that crosses the element every few seconds. */
fun Modifier.sheen(everyMs: Int = 3600): Modifier = composed {
    val x by rememberInfiniteTransition(label = "sheen").animateFloat(-1f, 3f, infiniteRepeatable(tween(everyMs, easing = FastOutSlowInEasing)), label = "x")
    drawWithContent {
        drawContent()
        if (x < 1.4f) {
            val w = size.width * .32f; val left = size.width * x
            rotate(12f, Offset(left + w / 2, size.height / 2)) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .5f), Color.Transparent), left, left + w), Offset(left, -size.height), Size(w, size.height * 3))
            }
        }
    }
}

/** Fades and rises once, the first time the item is shown. */
fun Modifier.enter(order: Int = 0): Modifier = composed {
    var shown by rememberSaveable { mutableStateOf(false) }
    val v = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) { if (!shown) { shown = true; v.animateTo(1f, tween(480, delayMillis = (order * 70).coerceAtMost(420), easing = FastOutSlowInEasing)) } else v.snapTo(1f) }
    graphicsLayer { alpha = v.value; translationY = (1f - v.value) * 60f; val s = .96f + .04f * v.value; scaleX = s; scaleY = s }
}

/** Soft halo that breathes around the account being worked on. */
fun Modifier.halo(color: Color, on: Boolean): Modifier = if (!on) this else composed {
    val p by rememberInfiniteTransition(label = "halo").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "p")
    drawBehind { drawCircle(color.copy(alpha = .45f * (1f - p)), size.minDimension / 2 * (1f + .38f * p)) }
}

private class Bit(r: Random) {
    val angle = (r.nextFloat() * 2 * PI).toFloat(); val speed = .35f + r.nextFloat(); val w = 9f + r.nextFloat() * 13f; val spin = (r.nextFloat() - .5f) * 1400f
    val color = listOf(Palette.Accent, Palette.Accent2, Palette.Warn, Palette.Gog, Color.White)[r.nextInt(5)]
}

/** One burst of confetti; does not repeat. */
@Composable
fun Confetti(modifier: Modifier) {
    val bits = remember { val r = Random(12); List(110) { Bit(r) } }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(2600, easing = LinearEasing)) }
    if (t.value < 1f) Canvas(modifier) {
        val p = t.value; val burst = 1f - (1f - p) * (1f - p) * (1f - p); val o = Offset(size.width / 2, size.height * .16f)
        for (b in bits) {
            val d = size.width * .75f * b.speed * burst
            val x = o.x + cos(b.angle) * d; val y = o.y + sin(b.angle) * d * .7f + size.height * .75f * p * p
            rotate(b.spin * p, Offset(x, y)) { drawRect(b.color.copy(alpha = (1f - p) * 1.2f.coerceAtMost(1f)), Offset(x - b.w / 2, y - b.w / 4), Size(b.w, b.w / 2)) }
        }
    }
}
