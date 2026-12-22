package app.wubz.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/** Each bar of the logo: left edge and length, in the units of public/brand/wubz-glyph.svg. */
private val BARS = listOf(104f to 90f, 150f to 210f, 196f to 300f, 242f to 160f, 288f to 300f, 334f to 210f, 380f to 90f)

/** The logo's beam draws itself, then the bars drop from it and bounce like a sound wave. */
@Composable
fun Opening(onDone: () -> Unit) {
    val beam = remember { Animatable(0f) }
    val bars = remember { BARS.map { Animatable(0f) } }
    val leave = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        beam.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        bars.mapIndexed { i, bar ->
            launch {
                delay(i * 35L)
                bar.animateTo(1f, spring(0.38f, Spring.StiffnessMediumLow))
            }
        }.also { drops ->
            // Leave while the last bar is still settling.
            launch { drops.joinAll() }
            delay(620)
        }
        leave.animateTo(1f, tween(220))
        onDone()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = 1f - leave.value }.background(Wubz.Background),
        Alignment.Center,
    ) {
        val ink = Wubz.Text
        Canvas(
            Modifier.size(132.dp, 118.dp).graphicsLayer {
                scaleX = 1f + leave.value * 0.25f
                scaleY = scaleX
            },
        ) {
            val unit = size.width / 356f
            val width = 356f * beam.value
            drawRoundRect(ink, Offset((178f - width / 2) * unit, 0f), Size(width * unit, 36f * unit), CornerRadius(18f * unit))
            BARS.forEachIndexed { i, (x, length) ->
                val h = length * bars[i].value.coerceAtLeast(0f)
                if (h > 0f) {
                    drawRoundRect(ink, Offset((x - 78f) * unit, 18f * unit), Size(28f * unit, h * unit), CornerRadius(14f * unit))
                }
            }
        }
    }
}
