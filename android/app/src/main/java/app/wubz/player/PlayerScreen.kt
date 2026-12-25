package app.wubz.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Pane { Cover, UpNext, Lyrics, Sound }

@Composable
fun PlayerScreen(model: AppModel, liked: Boolean, cover: Modifier, container: Modifier, onClose: () -> Unit) {
    val song = model.song ?: return
    val actions = LocalSongs.current
    val context = LocalContext.current
    var pane by rememberSaveable { mutableStateOf(Pane.Cover) }
    var video by rememberSaveable { mutableStateOf(false) }
    Box(
        // Takes every touch, so nothing behind it is pressed.
        container.fillMaxSize().background(Wubz.Background).pointerInput(Unit) { detectTapGestures {} },
    ) {
    var full by rememberSaveable { mutableStateOf(false) }
    val watched = if (video) rememberVideo(model, song, shown = pane == Pane.Cover) else null
    Ambient(song, model.settings.motion)
    // Pull the player down to close it.
    val far = with(LocalDensity.current) { 110.dp.toPx() }
    // Sticks to the finger, and only moves a finished picture: nothing is laid out or composed again.
    val pulled = remember { Animatable(0f) }
    val moves = rememberCoroutineScope()
    val drag = Modifier.draggable(
        rememberDraggableState { by -> moves.launch { pulled.snapTo((pulled.value + by).coerceAtLeast(0f)) } }, Orientation.Vertical, enabled = pane == Pane.Cover,
        onDragStopped = { speed ->
            if (pulled.value > far || speed > 2500) onClose()
            moves.launch { pulled.animateTo(0f, spring(0.85f, 700f)) }
        },
    )
    // The words are there before they are asked for.
    LaunchedEffect(song.id) { withContext(Dispatchers.IO) { runCatching { model.lyrics.get(song) } } }
    val motion = model.settings.motion
    Column(drag.fillMaxSize().graphicsLayer { translationY = pulled.value }.systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconAction(Icons.Down, "Close player", size = 30, onClick = onClose)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), Alignment.Center) {
                Pill(model.from, icon = Icons.Queue, small = true) { actions.sheet { Switcher(model) } }
            }
            IconAction(Icons.Video, "Show video", if (video) Wubz.AccentText else Wubz.Dim) { video = !video; full = false; pane = Pane.Cover }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (pane == Pane.Cover || pane == Pane.Lyrics) 24.dp else 8.dp), Alignment.Center) {
            AnimatedContent(
                pane, Modifier.fillMaxSize(), contentAlignment = Alignment.Center, label = "pane",
                transitionSpec = {
                    if (motion) (fadeIn(tween(220, 60)) + scaleIn(tween(280), 0.94f)) togetherWith (fadeOut(tween(140)) + scaleOut(tween(200), 0.94f))
                    else EnterTransition.None togetherWith ExitTransition.None
                },
            ) { shown -> Box(Modifier.fillMaxSize(), Alignment.Center) { when (shown) {
                Pane.Cover -> SwipeCover(model, song, cover, watched, full) { full = true }
                Pane.Sound -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { SoundPanel(model.settings, model) }
                Pane.UpNext -> {
                    val list = rememberLazyListState()
                    val sorter = rememberQueueSorter(model, list)
                    LazyColumn(Modifier.fillMaxSize(), list) { queue(model, sorter) }
                }
                Pane.Lyrics -> LyricsPane(model, song)
            } } }
        }
        Column(Modifier.padding(24.dp, 16.dp, 24.dp, 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val artist = model.artist(song)
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = Wubz.Text, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 28.sp)
                    OneLine(song.artist, Wubz.Dim, 16, modifier = Modifier.clickable(artist != null) { artist?.let { actions.open(Page.Songs(it)) } }.padding(vertical = 4.dp))
                }
                IconAction(if (liked) Icons.Heart else Icons.HeartLine, if (liked) "Unlike" else "Like", if (liked) Wubz.AccentText else Wubz.Dim) { model.store.toggleLike(song) }
            }
            model.problem?.let { Text(it, color = Wubz.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            SeekBar(model)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconAction(Icons.Shuffle, "Shuffle what’s next", Wubz.Dim, onClick = model::shuffleUpcoming)
                SkipButton(-1, onClick = model::previous)
                PlayButton(model)
                SkipButton(1, onClick = model::next)
                val (icon, label) = when (model.repeat) {
                    Player.REPEAT_MODE_ONE -> Icons.RepeatOne to "Repeating this song"
                    Player.REPEAT_MODE_ALL -> Icons.Repeat to "Repeating the queue"
                    else -> Icons.Repeat to "Repeat is off"
                }
                IconAction(icon, label, if (model.repeat == Player.REPEAT_MODE_OFF) Wubz.Dim else Wubz.AccentText, onClick = model::cycleRepeat)
            }
            // Up next, Lyrics and Sound get this room.
            if (pane == Pane.Cover) Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.SpaceBetween) {
                IconAction(Icons.Plus, "Add to playlist", Wubz.Dim) { actions.sheet { AddToPlaylist(model, listOf(song)) } }
                IconAction(Icons.Radio, "Start song radio", Wubz.Dim, 22) { model.radio(song) }
                val sleep by Extras.sleepAt.collectAsStateWithLifecycle()
                IconAction(Icons.Moon, if (sleep == null) "Speed and sleep timer" else "Speed and sleep timer, timer is on", if (sleep == null) Wubz.Dim else Wubz.AccentText, 22) { actions.sheet { SheetTitle("Speed and sleep"); SpeedChoice(model.settings); SleepTimer() } }
                IconAction(Icons.Share, "Share", Wubz.Dim, 22) { share(context, song.title, "https://youtu.be/${song.videoIds[0]}") }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.Center) {
                for ((p, name) in listOf(Pane.UpNext to "Up next", Pane.Lyrics to "Lyrics", Pane.Sound to "Sound")) {
                    Box(
                        Modifier.height(52.dp).clip(Wubz.Corner).clickable { pane = if (pane == p) Pane.Cover else p }.padding(horizontal = 18.dp),
                        Alignment.Center,
                    ) {
                        Text(name, color = if (pane == p) Wubz.Text else Wubz.Dim, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
    if (full && watched != null) FullScreen(model, watched, song) { full = false }
    }
}

/** Gives way under the finger and springs back. */
@Composable
private fun Modifier.springy(touch: InteractionSource): Modifier {
    val down by touch.collectIsPressedAsState()
    val size = animateFloatAsState(if (down) 0.88f else 1f, spring(0.5f, 900f), label = "press")
    return graphicsLayer { scaleX = size.value; scaleY = size.value }
}

/** Rounder while the music rests. */
@Composable
private fun PlayButton(model: AppModel) {
    val round by animateIntAsState(if (model.playing) 34 else 50, spring(0.6f, 400f), label = "button")
    val touch = remember { MutableInteractionSource() }
    Box(Modifier.springy(touch).size(68.dp).clip(RoundedCornerShape(round)).background(Wubz.Highlight).clickable(touch, ripple(), onClick = model::toggle), Alignment.Center) {
        PlayPause(model, 36, Wubz.OnAccent)
    }
}

/** To the next song, or back: [way] is 1 or -1. Its arrow leaps the way the songs go. */
@Composable
fun SkipButton(way: Int, plain: Boolean = false, ink: Color = Wubz.Text, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val leap = remember { Animatable(0f) }
    val moves = rememberCoroutineScope()
    Box(
        Modifier.springy(touch).size(if (plain) 46.dp else 52.dp).clip(CircleShape).background(if (plain) Color.Transparent else ink.copy(alpha = 0.1f))
            .clickable(touch, ripple(), onClickLabel = null, role = Role.Button) {
                onClick()
                moves.launch {
                    leap.animateTo(1f, tween(70))
                    leap.animateTo(0f, spring(0.45f, 700f))
                }
            }.semantics { contentDescription = if (way > 0) "Next" else "Previous" },
        Alignment.Center,
    ) {
        Canvas(Modifier.size(if (plain) 22.dp else 24.dp).graphicsLayer { translationX = leap.value * way * 5.dp.toPx(); scaleX = way.toFloat() }) {
            val u = size.width / 24
            val round = Stroke(3.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Drawn with a thick round line around it, so its corners are soft.
            val arrow = Path().apply { moveTo(5.2f * u, 5.6f * u); lineTo(14.6f * u, 12 * u); lineTo(5.2f * u, 18.4f * u); close() }
            drawPath(arrow, ink)
            drawPath(arrow, ink, style = round)
            drawLine(ink, Offset(20 * u, 5.4f * u), Offset(20 * u, 18.6f * u), 3.2f * u, StrokeCap.Round)
        }
    }
}

/** The cover's colors, spread over the screen. A tiny picture drawn large is already a blur. */
@Composable
private fun Ambient(song: Song, motion: Boolean) {
    val context = LocalContext.current
    Crossfade(song, animationSpec = tween(if (motion) 350 else 0), label = "colors") { s ->
        val dots = remember(s.id) { ImageRequest.Builder(context).data(s.cover).size(12).allowHardware(false).build() }
        AsyncImage(dots, null, Modifier.fillMaxSize(), alpha = 0.42f, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Wubz.Background.copy(alpha = 0.35f), 0.6f to Wubz.Background.copy(alpha = 0.55f), 1f to Wubz.Background)))
}

/** Another playlist without leaving the player. */
@Composable
private fun Switcher(model: AppModel) {
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    val close = LocalSongs.current.sheet
    SheetTitle("Switch playlist")
    for (p in (saved + model.catalog.playlists).filter { it.songs.isNotEmpty() }) {
        Row(Modifier.fillMaxWidth().padding(20.dp, 7.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Mosaic(p.songs, Modifier.size(46.dp))
            Column(Modifier.weight(1f)) {
                OneLine(p.name, weight = FontWeight.Medium)
                OneLine(songCount(p.songs.size), Wubz.Dim, 13)
            }
            Pill("Queue") { model.addAll(p.songs); model.say("${p.name} added to queue"); close(null) }
            Pill("Play now", selected = true) { model.play(p.songs, p.songs[0], p.name); close(null) }
        }
    }
}

@Composable
fun SeekBar(model: AppModel, dim: Color = Wubz.Dim, ink: Color = Wubz.Highlight, rest: Color = Wubz.Line, onTouch: () -> Unit = {}) {
    val position = rememberPosition(model)
    val duration = model.duration().coerceAtLeast(1.0)
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: position.toFloat().coerceIn(0f, duration.toFloat())
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        OneLine(clock(shown.toDouble()), dim, 12)
        Line(shown, { drag = it; onTouch() }, 0f..duration.toFloat(), "Seek", Modifier.weight(1f), ink, rest) {
            drag?.let { model.seek(it.toDouble()) }
            drag = null
        }
        OneLine(clock(duration), dim, 12)
    }
}

fun clock(seconds: Double) = String.format(Locale.ROOT, "%d:%02d", seconds.toInt() / 60, seconds.toInt() % 60)

private sealed interface Words {
    data object Loading : Words
    data object None : Words
    data object Offline : Words
    data class Ready(val lyrics: Lyrics) : Words
}

@Composable
fun LyricsPane(model: AppModel, song: Song, size: Int = 22) {
    val words by produceState<Words>(Words.Loading, song.id) {
        value = Words.Loading
        value = try {
            withContext(Dispatchers.IO) { model.lyrics.get(song) }?.let { Words.Ready(it) } ?: Words.None
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Words.Offline
        }
    }
    when (val w = words) {
        Words.Loading -> Text("Finding lyrics…", color = Wubz.Dim)
        Words.None -> Text("No lyrics for this song", color = Wubz.Dim)
        Words.Offline -> Text("Can’t load lyrics right now", color = Wubz.Dim)
        is Words.Ready -> if (w.lyrics.lines.isEmpty()) PlainLyrics(w.lyrics.plain) else TimedLyrics(model, song, w.lyrics, size)
    }
}

@Composable
private fun PlainLyrics(text: String) {
    val lines = remember(text) { text.lines() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 24.dp)) {
        itemsIndexed(lines) { _, l -> Text(l, Modifier.padding(vertical = 3.dp), Wubz.Text, fontSize = 17.sp) }
    }
}

@Composable
private fun TimedLyrics(model: AppModel, song: Song, lyrics: Lyrics, size: Int) {
    val part = model.partStart()
    val nudge = model.settings.nudges[song.id] ?: 0.0
    val shift = lyrics.shift(song, model.songLength()) - part + nudge
    val speed = model.settings.speed
    var active by remember(lyrics) { mutableIntStateOf(-1) }
    // Looks again exactly when the next line is due, and twice a second for seeking and loading.
    LaunchedEffect(lyrics, shift, speed, model.playing) {
        while (true) {
            val at = model.position() - shift
            active = lyrics.lineAt(at)
            delay(if (model.playing) lyrics.untilNext(active, at, speed) else 250)
        }
    }
    val state = rememberLazyListState()
    val dragging by state.interactionSource.collectIsDraggedAsState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragging) { touchedAt = if (dragging) Long.MAX_VALUE else if (touchedAt > 0) System.currentTimeMillis() else 0 }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val third = constraints.maxHeight / 3
        // Follow the song, but leave the list alone just after it was scrolled by hand.
        LaunchedEffect(active) {
            if (active >= 0 && System.currentTimeMillis() - touchedAt > 4000) state.animateScrollToItem(active, -third)
        }
        LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(top = 48.dp, bottom = maxHeight / 2)) {
            itemsIndexed(lyrics.lines) { i, l ->
                val ink by animateColorAsState(if (i == active) Wubz.Text else Wubz.Dim.copy(alpha = 0.6f), tween(250), label = "line")
                Text(
                    l.text,
                    Modifier.fillMaxWidth().clickable { model.seek((l.time + shift).coerceAtLeast(0.0)) }.padding(vertical = 8.dp),
                    ink,
                    fontSize = size.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = (size * 1.35f).sp,
                )
            }
        }
        // Moves the words for this song. WUBZ remembers it.
        Row(Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Wubz.Raised.copy(alpha = 0.85f)), verticalAlignment = Alignment.CenterVertically) {
            Nudge("−", "Lyrics earlier") { model.settings.nudge(song.id, (model.settings.nudges[song.id] ?: 0.0) - 0.1) }
            OneLine(f(if (nudge == 0.0) "%.1f s" else "%+.1f s", nudge.toFloat()), Wubz.Dim, 13)
            Nudge("+", "Lyrics later") { model.settings.nudge(song.id, (model.settings.nudges[song.id] ?: 0.0) + 0.1) }
        }
    }
}

/** One step for a tap, and on and on while it is held. */
@Composable
private fun Nudge(sign: String, label: String, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    Box(
        Modifier.size(44.dp).pointerInput(Unit) {
            detectTapGestures(onPress = {
                coroutineScope {
                    step()
                    val more = launch {
                        delay(450)
                        while (true) {
                            step()
                            delay(90)
                        }
                    }
                    tryAwaitRelease()
                    more.cancel()
                }
            })
        }.semantics {
            role = Role.Button
            contentDescription = label
            onClick { step(); true }
        },
        Alignment.Center,
    ) { Text(sign, color = Wubz.Text, fontSize = 20.sp) }
}
