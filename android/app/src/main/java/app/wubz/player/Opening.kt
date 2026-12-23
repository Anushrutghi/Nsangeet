package app.wubz.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

// Milliseconds. The website's opening (app/globals.css) uses the same numbers.
private val BEATS = listOf(620f, 940f)
private const val BEAT = 320f
private const val LEAVE = 1320f
private const val END = 1560f

private val Drop = CubicBezierEasing(0.3f, 1.7f, 0.5f, 1f)
private val Out = CubicBezierEasing(0f, 0f, 0.58f, 1f)
private val InOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

private fun part(now: Float, start: Float, length: Float, easing: Easing = LinearEasing) =
    easing.transform(((now - start) / length).coerceIn(0f, 1f))

/** How hard a beat hits right now: quickly up, slowly back. */
private fun hit(now: Float, start: Float): Float {
    val p = part(now, start, BEAT)
    return if (p < 0.3f) Out.transform(p / 0.3f) else 1f - InOut.transform((p - 0.3f) / 0.7f)
}

/**
 * The logo's bars drop, then hit twice like a bass: wub, wub. One clock moves everything,
 * so the bars, the rings and the name stay on the beat. The first picture is the same as
 * the phone's own start screen (drawable/splash.xml). A tap skips it.
 */
@Composable
fun Opening(look: LogoLook, onDone: () -> Unit) {
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        clock.animateTo(END, tween(END.toInt(), easing = LinearEasing))
        onDone()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = 1f - part(clock.value, LEAVE, END - LEAVE) }
            .background(Wubz.Background).pointerInput(Unit) { detectTapGestures { onDone() } },
        Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val now = clock.value
            val side = 112.dp.toPx()
            val corner = 112f * side / 512f
            for (start in BEATS) {
                val p = part(now, start, 560f, Out)
                if (p > 0f && p < 1f) {
                    val wide = side * (1f + p * 1.1f)
                    drawRoundRect(
                        look.ring, Offset(center.x - wide / 2, center.y - wide / 2), Size(wide, wide),
                        CornerRadius(corner * wide / side), alpha = (1f - p) * 0.7f, style = Stroke(2.dp.toPx()),
                    )
                }
            }
            val grow = 1f + 0.07f * BEATS.maxOf { hit(now, it) } + 0.25f * part(now, LEAVE, END - LEAVE)
            scale(grow, center) {
                translate(center.x - side / 2, center.y - side / 2) {
                    drawLogo(side, look) { i, bar ->
                        val fall = part(now, 80f + abs(i - 3) * 40f, 420f, Drop)
                        bar.length * fall + bar.beats.indices.sumOf { (bar.beats[it] * hit(now, BEATS[it])).toDouble() }.toFloat()
                    }
                }
            }
        }
        Row(Modifier.offset(y = 108.dp)) {
            "WUBZ".forEachIndexed { i, letter ->
                Text(
                    letter.toString(),
                    Modifier.graphicsLayer {
                        val p = part(clock.value, BEATS[i / 2] + i % 2 * 60f, 260f, Out)
                        alpha = p
                        translationY = (1f - p) * 14.dp.toPx()
                    },
                    Wubz.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp,
                )
            }
        }
    }
}
