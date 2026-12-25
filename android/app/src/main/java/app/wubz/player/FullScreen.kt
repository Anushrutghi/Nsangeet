package app.wubz.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STEP = 10

private tailrec fun Context.activity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

/**
 * The video on the whole screen, turned the way it was filmed. A tap shows the buttons, two taps at a side move
 * ten seconds, and pulling it down goes back to the player.
 */
@Composable
fun FullScreen(model: AppModel, state: VideoState, song: Song, onExit: () -> Unit) {
    val exit by rememberUpdatedState(onExit)
    val motion = model.settings.motion
    WholeScreen(state.shape)
    val view = LocalView.current
    DisposableEffect(model.playing) {
        view.keepScreenOn = model.playing
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { exit() }

    var buttons by remember { mutableStateOf(true) }
    // Counts up with every touch, so the buttons stay while they are used.
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(buttons, touches, model.playing, song.id) {
        if (!buttons || !model.playing) return@LaunchedEffect
        delay(3_500)
        buttons = false
    }
    var filled by rememberSaveable { mutableStateOf(false) }
    // -1 or 1 just after ten seconds back or on.
    var skipped by remember { mutableIntStateOf(0) }
    var skips by remember { mutableIntStateOf(0) }
    LaunchedEffect(skips) {
        if (skips == 0) return@LaunchedEffect
        delay(600)
        skipped = 0
    }
    fun skip(way: Int) {
        // Never past the end, which would start the next song.
        model.seek((model.position() + way * STEP).coerceIn(0.0, (model.duration() - 2).coerceAtLeast(0.0)))
        skipped = way
        skips++
        touches++
    }

    val open = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(0.9f, 420f)) }
    val pulled = remember { Animatable(0f) }
    val moves = rememberCoroutineScope()
    val far = with(LocalDensity.current) { 90.dp.toPx() }

    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = open.value.coerceIn(0f, 1f) }.background(Color.Black).clipToBounds()
            .draggable(
                rememberDraggableState { by -> moves.launch { pulled.snapTo((pulled.value + by).coerceAtLeast(0f)) } }, Orientation.Vertical,
                onDragStopped = { speed ->
                    if (pulled.value > far || speed > 2500) exit()
                    moves.launch { pulled.animateTo(0f, spring(0.85f, 700f)) }
                },
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { buttons = !buttons },
                    onDoubleTap = { if (it.x < size.width * 0.38f) skip(-1) else if (it.x > size.width * 0.62f) skip(1) else model.toggle() },
                )
            }
            .semantics {
                contentDescription = "Video"
                onClick("Show or hide the buttons") { buttons = !buttons; true }
            },
        Alignment.Center,
    ) {
        val wide = maxWidth / maxHeight > state.shape
        // Whole, with black at two sides, or filling the screen, with two sides cut off.
        val (w, h) = if (wide != filled) maxHeight * state.shape to maxHeight else maxWidth to maxWidth / state.shape
        val zoom by animateFloatAsState(if (state.ready == song.id) 1f else 0f, tween(if (motion) 260 else 0), label = "video")
        val side = minOf(maxWidth, maxHeight) * 0.62f
        Box(
            Modifier.graphicsLayer {
                translationY = pulled.value
                val size = (0.92f + 0.08f * open.value) * (1 - pulled.value / 3000).coerceAtLeast(0.7f)
                scaleX = size
                scaleY = size
            },
            Alignment.Center,
        ) {
            Cover(song, Modifier.size(side).graphicsLayer { alpha = (1 - zoom) * 0.8f }, large = true)
            VideoSurface(state, Modifier.requiredSize(w, h).graphicsLayer { alpha = zoom })
        }

        AnimatedVisibility(buttons, enter = fadeIn(tween(160)), exit = fadeOut(tween(240))) {
            Box(Modifier.fillMaxSize().background(SHADE).windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    IconAction(Icons.Down, "Leave full screen", Color.White, 30) { exit() }
                    Column(Modifier.weight(1f)) {
                        OneLine(song.title, Color.White, 17, FontWeight.Bold)
                        OneLine(song.artist, SOFT, 13)
                    }
                    IconAction(if (filled) Icons.Fit else Icons.Fill, if (filled) "Show the whole video" else "Fill the screen", Color.White) { filled = !filled; touches++ }
                }
                Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(34.dp), Alignment.CenterVertically) {
                    SkipButton(-1, ink = Color.White) { touches++; model.previous() }
                    Box(Modifier.size(76.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), Alignment.Center) { PlayPause(model, 42, Color.White) }
                    SkipButton(1, ink = Color.White) { touches++; model.next() }
                }
                Box(Modifier.align(Alignment.BottomCenter)) {
                    val line = Wubz.accent.color?.let { Color(it) } ?: Color.White
                    SeekBar(model, SOFT, line, Color.White.copy(alpha = 0.3f)) { touches++ }
                }
            }
        }
        if (state.ready != song.id) VideoNote(state, song, Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp))
        for (way in listOf(-1, 1)) AnimatedVisibility(
            skipped == way, Modifier.align(if (way < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 40.dp),
            enter = fadeIn(tween(80)), exit = fadeOut(tween(260)),
        ) {
            Text(
                if (way < 0) "−$STEP s" else "+$STEP s",
                Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(20.dp, 14.dp), Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Why there is no video to see yet. */
@Composable
fun VideoNote(state: VideoState, song: Song, modifier: Modifier) = Text(
    if (state.failed == song.id) "No video for this song right now" else "Loading the video…",
    modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(14.dp, 7.dp), Color.White, fontSize = 13.sp,
)

private val SOFT = Color.White.copy(alpha = 0.75f)
private val SHADE = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.7f), 0.35f to Color.Black.copy(alpha = 0.25f), 0.65f to Color.Black.copy(alpha = 0.25f), 1f to Color.Black.copy(alpha = 0.75f))

/** Hides the clock and the phone's buttons, and turns the screen to fit the video, for as long as this is shown. */
@Composable
private fun WholeScreen(shape: Float) {
    val activity = LocalContext.current.activity() ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val cutout = if (Build.VERSION.SDK_INT >= 28) window.attributes.layoutInDisplayCutoutMode else 0
        val turned = activity.requestedOrientation
        fun aroundCamera(mode: Int) {
            if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = mode }
        }
        if (Build.VERSION.SDK_INT >= 28) aroundCamera(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            aroundCamera(cutout)
            activity.requestedOrientation = turned
        }
    }
    val tall = shape < 0.95f
    LaunchedEffect(tall) {
        activity.requestedOrientation = if (tall) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
}
