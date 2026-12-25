package app.wubz.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The covers as one endless row: the song that is on, with its neighbours at both sides. A place in the row never
 * changes, only what is looked at, so an animation can go on through any number of song changes without a jump.
 */
class CoverRow(first: Song) {
    private val songs = mutableMapOf(0 to first)

    /** The place of the song that is on. */
    var center = 0
        private set

    /** What is looked at; between two places while it moves. */
    val look = Animatable(0f)

    fun at(place: Int): Song? = songs[place]

    /** The places to draw. */
    val places get() = songs.keys.sorted()

    /** The song that is on, and its neighbours. [heading]: which way the user went, for when both sides fit. */
    fun show(now: Song, before: Song?, after: Song?, heading: Int) {
        if (songs[center]?.id != now.id) {
            val way = if (heading < 0) -1 else 1
            center += if (songs[center + way]?.id == now.id) way else if (songs[center - way]?.id == now.id) -way else way
        }
        songs[center] = now
        for ((place, song) in listOf(center - 1 to before, center + 1 to after)) if (song == null) songs.remove(place) else songs[place] = song
        songs.keys.removeAll { abs(it - center) > 2 }
    }
}

/** Which way a let-go cover goes: 1 to the next song, -1 to the one before, 0 back. [far] is in covers, [speed] in covers a second. */
fun swipeWay(far: Float, speed: Float, hasBefore: Boolean, hasAfter: Boolean): Int = when {
    // A quick flick back means no, however far it was pulled.
    far > 0 && hasAfter && (speed > 0.9f || far > 0.22f && speed > -0.9f) -> 1
    far < 0 && hasBefore && (speed < -0.9f || far < -0.22f && speed < 0.9f) -> -1
    else -> 0
}

/** The cover, or the [video] when it is on; swipe it to change songs. [full]: the video fills the screen instead. */
@Composable
fun SwipeCover(model: AppModel, song: Song, cover: Modifier, video: VideoState?, full: Boolean, onFull: () -> Unit) = BoxWithConstraints(
    Modifier.fillMaxSize().semantics { contentDescription = "Swipe to change songs" }, Alignment.Center,
) {
    val side = minOf(maxWidth, maxHeight, 460.dp)
    // Neighbours wait just outside the screen, which is a little wider than this.
    val step = with(LocalDensity.current) { ((maxWidth + side) / 2 + 32.dp).toPx() }
    val motion = model.settings.motion
    val before = model.neighbour(-1)
    val after = model.neighbour(1)
    val row = remember { CoverRow(song) }
    row.show(song, before, after, model.heading)
    val center = row.center
    val moves = rememberCoroutineScope()
    LaunchedEffect(center) {
        if (motion) {
            // Many songs further, only the last step is shown.
            val left = center - row.look.value
            if (abs(left) > 1.5f) row.look.snapTo(center - sign(left))
            row.look.animateTo(center.toFloat(), SETTLE)
        } else row.look.snapTo(center.toFloat())
    }
    val seen = video?.ready == song.id
    val showing by animateFloatAsState(if (seen) 1f else 0f, tween(if (seen) 220 else 0), label = "video")
    Box(
        Modifier.fillMaxSize().draggable(
            rememberDraggableState { by ->
                val far = row.look.value - row.center
                val stuck = if (by < 0) far >= 0 && after == null else far <= 0 && before == null
                // At once, not with the next picture: the cover must stay under the finger.
                moves.launch(start = CoroutineStart.UNDISPATCHED) { row.look.snapTo(row.look.value - by / step * if (stuck) 0.25f else 1f) }
            },
            Orientation.Horizontal,
            onDragStopped = { pixels ->
                val speed = -pixels / step
                val from = row.center
                val way = swipeWay(row.look.value - from, speed, before != null, after != null)
                moves.launch {
                    if (way > 0) model.next() else if (way < 0) model.previousSong()
                    if (motion) row.look.animateTo((from + way).toFloat(), SETTLE, speed) else row.look.snapTo(from.toFloat())
                    // The player didn't follow, as at the end of a list that just changed.
                    if (way != 0) {
                        delay(500)
                        if (row.center == from) row.look.animateTo(from.toFloat(), SETTLE)
                    }
                }
            },
        ),
        Alignment.Center,
    ) {
        for (place in row.places) {
            val s = row.at(place)
            if (s != null) key(place) {
                Cover(
                    s,
                    Modifier.size(side).then(if (place == center) cover else Modifier).graphicsLayer {
                        val far = place - row.look.value
                        translationX = far * step
                        val size = 1 - 0.1f * abs(far).coerceAtMost(1f)
                        scaleX = size
                        scaleY = size
                        alpha = if (abs(far) >= 1.2f) 0f else if (place == center) 1 - showing else 1f
                    },
                    large = true,
                )
            }
        }
        if (video != null) {
            Box(
                Modifier.graphicsLayer { translationX = (center - row.look.value) * step }
                    .fillMaxWidth().aspectRatio(video.shape.coerceIn(0.6f, 2.4f)).clip(Wubz.Corner),
            ) {
                // On the whole screen it is drawn there instead.
                if (!full) VideoSurface(video, Modifier.fillMaxSize().graphicsLayer { alpha = showing })
                Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))) {
                    IconAction(Icons.Full, "Full screen", Color.White, onClick = onFull)
                }
            }
            if (!seen) VideoNote(video, song, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp))
        }
    }
}

private val SETTLE = spring<Float>(0.92f, 420f, 0.0005f)
