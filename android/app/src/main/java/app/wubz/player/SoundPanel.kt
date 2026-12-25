package app.wubz.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs

internal val EQ_PRESETS = listOf(
    listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f) to "Flat",
    listOf(4f, 5f, 3f, 0f, -2f, -1f, 1f, 3f, 4f, 4f) to "Rock",
    listOf(-1f, 2f, 3f, 1f, -1f, 1f, 2f, 3f, 3f, 2f) to "Pop",
    listOf(-4f, -3f, -2f, -1f, 1f, 3f, 5f, 4f, 1f, 0f) to "Vocal",
    listOf(6f, 7f, 5f, 1f, -2f, -1f, 1f, 1f, 2f, 3f) to "Hip-hop",
    listOf(7f, 6f, 3f, -1f, -3f, -1f, 1f, 3f, 5f, 6f) to "Electronic",
    listOf(-1f, 1f, 3f, 2f, 0f, 0f, 1f, 3f, 4f, 3f) to "Acoustic",
    listOf(9f, 9f, 6f, 1f, -2f, -1f, 0f, 0f, 0f, 0f) to "Deep bass",
    listOf(-2f, -2f, -1f, -1f, -1f, 0f, 3f, 5f, 6f, 6f) to "Bright",
    listOf(-7f, -5f, -2f, 0f, 2f, 3f, 2f, 0f, -3f, -5f) to "Late night",
)

/** Everything about the sound. With a [model] it also has the parts about the playing song. */
@Composable
fun SoundPanel(settings: Settings, model: AppModel? = null) {
    val s = settings.sound
    fun set(change: Sound.() -> Sound) {
        settings.sound = settings.sound.change()
        if (!settings.effectsOn) settings.effectsOn = true
    }
    fun percent(v: Float) = f("%.0f%%", v * 100)
    Toggle(
        "Sound effects", settings.effectsOn,
        if (settings.effectsOn) "Turn off to hear songs as they were made" else "Off. What you chose is kept for when you turn it on",
    ) { settings.effectsOn = it }
    val song = model?.song
    if (song != null) Toggle(
        "Only for this song", settings.onlyThisSong,
        if (settings.onlyThisSong) "WUBZ remembers this sound for ${song.title}" else "These changes are for every song",
    ) { settings.onlyThisSong = it }
    Choice("Effect", Effect.entries.map { it to it.label }, settings.effect) { it?.let { e -> settings.apply(e) } }
    val effect = settings.effect
    if (effect != null && effect != Effect.Normal) {
        Amount("Strength", s.strength, 0.2f..1f, percent(s.strength)) { v -> v.step(0.05f).let { if (it != s.strength) settings.apply(effect, it) } }
    }
    val mono by Extras.mono.collectAsStateWithLifecycle()
    if (mono && s.voice > 0f && settings.effectsOn) Hint("This song is the same in both ears, so the voice can’t be told apart. Try another upload of it.")
    Choice("Equalizer", EQ_PRESETS + settings.ownEqs.map { it.bands to it.name }, s.equalizer) { set { copy(equalizer = it) } }
    EqualizerGraph(settings) { bands -> set { copy(equalizer = bands) } }
    OwnEqualizers(settings)
    Row(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
        HoldToCompare(settings)
        Pill("Reset") { set { Sound(times = times, turn = turn) } }
    }
    Amount("Bass", s.bass, 0f..12f, f("+%.0f dB", s.bass)) { v -> set { copy(bass = v.step(1f)) } }
    Amount("Remove the voice", s.voice, 0f..1f, percent(s.voice)) { v -> set { copy(voice = v.step(0.05f)) } }
    Amount("Wide", s.wide, 0f..1f, percent(s.wide)) { v -> set { copy(wide = v.step(0.05f)) } }
    Amount("Reverb", s.reverb, 0f..1f, percent(s.reverb)) { v -> set { copy(reverb = v.step(0.05f)) } }
    Amount("Around your head", s.spin, 0f..1f, percent(s.spin)) { v -> set { copy(spin = v.step(0.05f)) } }
    if (s.spin > 0f) Amount("One round takes", s.turn, 4f..20f, f("%.0f s", s.turn)) { v -> set { copy(turn = v.step(1f)) } }
    Amount("Old cassette", s.tape, 0f..1f, percent(s.tape)) { v -> set { copy(tape = v.step(0.05f)) } }
    Amount("Small radio", s.radio, 0f..1f, percent(s.radio)) { v -> set { copy(radio = v.step(0.05f)) } }
    Amount("Under water", s.water, 0f..1f, percent(s.water)) { v -> set { copy(water = v.step(0.05f)) } }
    Amount("Speed", s.speed, 0.5f..2f, f("%.2f×", s.speed)) { v -> set { copy(speed = v.step(0.05f)) } }
    Amount("Pitch", s.pitch, 0.5f..1.5f, f("%.2f×", s.pitch)) { v -> set { copy(pitch = v.step(0.05f)) } }
    if (model != null) PlayMore(settings, model)
}

/** Saves the equalizer under a name, or deletes one that was saved. */
@Composable
private fun OwnEqualizers(settings: Settings) {
    val now = settings.sound.equalizer
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val saved = settings.ownEqs.find { it.bands == now }
    fun save() {
        settings.saveEq(name)
        naming = false
        name = ""
    }
    if (naming) {
        Field(name, { name = it.take(24) }, "Name, like My headphones", Modifier.padding(16.dp, 8.dp), label = "Equalizer name", onDone = ::save)
    }
    Row(Modifier.padding(16.dp, 4.dp), Arrangement.spacedBy(8.dp)) {
        if (naming) {
            Pill("Save", selected = true, onClick = ::save)
            Pill("Cancel") { naming = false }
        } else if (saved != null) Pill("Delete “${saved.name}”") { settings.removeEq(saved.name) }
        else if (EQ_PRESETS.none { it.first == now }) Pill("Save this equalizer") { naming = true }
    }
}

/** Play the song a few times, or one part of it over and over. */
@Composable
private fun PlayMore(settings: Settings, model: AppModel) {
    val party by Extras.party.collectAsStateWithLifecycle()
    if (party != null) return
    val played by Extras.played.collectAsStateWithLifecycle()
    val loop by Extras.loop.collectAsStateWithLifecycle()
    val times = settings.sound.times
    Choice("Play this song", listOf(1 to "Once", 2 to "2 times", 3 to "3 times", 5 to "5 times", 10 to "10 times"), times) {
        settings.sound = settings.sound.copy(times = it)
    }
    if (times > 1) Hint("Now playing it for time ${(played + 1).coerceAtMost(times)} of $times.")
    OneLine("Loop a part", size = 16, modifier = Modifier.padding(16.dp, 8.dp))
    val l = loop
    Chips {
        Pill(if (l == null) "Start here" else "From ${clock(l.start)}", l != null) { Extras.loop.value = Loop(model.position()) }
        if (l != null) Pill(l.end?.let { "To ${clock(it)}" } ?: "End here", l.end != null) {
            val at = model.position()
            if (at >= l.start + 1) Extras.loop.value = l.copy(end = at) else model.say("Let it play a little longer first")
        }
        if (l != null) Pill("Stop loop") { Extras.loop.value = null }
    }
    Hint(if (l == null) "Tap when the part you like begins, then again when it ends." else if (l.end == null) "Now tap “End here” when the part is over." else "This part plays again and again.")
}

@Composable
private fun HoldToCompare(settings: Settings) {
    val on = settings.original
    // Never leave the sound off when this goes away while it is held.
    DisposableEffect(Unit) { onDispose { if (settings.original) settings.hearOriginal(false) } }
    Box(
        Modifier.height(38.dp).clip(RoundedCornerShape(50)).background(if (on) Wubz.Highlight else Wubz.Raised)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    settings.hearOriginal(true)
                    tryAwaitRelease()
                    settings.hearOriginal(false)
                })
            }.padding(horizontal = 16.dp),
        Alignment.Center,
    ) { Text("Hold to hear the original", color = if (on) Wubz.OnAccent else Wubz.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

private const val MOST = 12f

/** The equalizer as one line to pull into shape, with the music moving behind it. */
@Composable
private fun EqualizerGraph(settings: Settings, onChange: (List<Float>) -> Unit) {
    val levels = rememberLevels()
    val eq = settings.sound.equalizer
    val shown = eq.map { animateFloatAsState(it, spring(0.7f, Spring.StiffnessMedium), label = "band") }
    val line = Wubz.Highlight
    val faint = Wubz.Line
    val knob = if (Wubz.palette.dark) Color.White else Wubz.Highlight
    Column(Modifier.padding(horizontal = 10.dp)) {
        Box(Modifier.fillMaxWidth().height(180.dp)) {
            // The music moves all the time and the curve hardly ever, so each has its own layer.
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                val edge = 12.dp.toPx()
                val room = size.height - edge * 2
                val wide = size.width / levels.value.size
                levels.value.forEachIndexed { i, v ->
                    val h = v * room
                    drawRoundRect(line, Offset(i * wide + 4.dp.toPx(), size.height - edge - h), Size(wide - 8.dp.toPx(), h), CornerRadius(6.dp.toPx()), alpha = 0.12f)
                }
            }
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                val edge = 12.dp.toPx()
                val room = size.height - edge * 2
                fun y(db: Float) = edge + room * (0.5f - db / (MOST * 2))
                for (db in listOf(-MOST, 0f, MOST)) drawLine(faint, Offset(0f, y(db)), Offset(size.width, y(db)), 1.dp.toPx())
                val step = size.width / shown.size
                val dots = shown.mapIndexed { i, v -> Offset(step * (i + 0.5f), y(v.value)) }
                val curve = Path().apply {
                    moveTo(0f, dots[0].y)
                    lineTo(dots[0].x, dots[0].y)
                    dots.zipWithNext { a, b ->
                        val half = (a.x + b.x) / 2
                        cubicTo(half, a.y, half, b.y, b.x, b.y)
                    }
                    lineTo(size.width, dots.last().y)
                }
                val under = Path().apply {
                    addPath(curve)
                    lineTo(size.width, size.height - edge)
                    lineTo(0f, size.height - edge)
                    close()
                }
                drawPath(under, Brush.verticalGradient(listOf(line.copy(alpha = 0.35f), line.copy(alpha = 0f))))
                drawPath(curve, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                for (d in dots) drawCircle(knob, 7.dp.toPx(), d)
            }
            Row(Modifier.fillMaxSize()) {
                Fx.BANDS.forEachIndexed { i, hz ->
                    fun set(db: Float) {
                        val now = settings.sound.equalizer
                        val to = db.coerceIn(-MOST, MOST).step(1f)
                        if (to != now[i]) onChange(now.mapIndexed { j, old -> if (j == i) to else old })
                    }
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .pointerInput(i) {
                                val edge = 12.dp.toPx()
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    val room = size.height - edge * 2
                                    val start = settings.sound.equalizer[i]
                                    val knob = edge + room * (0.5f - start / (MOST * 2))
                                    // A finger that isn't on a knob wants to scroll the page.
                                    if (abs(down.position.y - knob) > 24.dp.toPx()) return@awaitEachGesture
                                    down.consume()
                                    drag(down.id) {
                                        it.consume()
                                        set(start + (down.position.y - it.position.y) / room * MOST * 2)
                                    }
                                }
                            }
                            .semantics {
                                contentDescription = if (hz < 1000) "$hz hertz" else "${hz / 1000} kilohertz"
                                stateDescription = f("%+.0f decibels", eq[i])
                                progressBarRangeInfo = ProgressBarRangeInfo(eq[i], -MOST..MOST, 23)
                                setProgress { set(it); true }
                            },
                    )
                }
            }
        }
        Row {
            Fx.BANDS.forEachIndexed { i, hz ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    OneLine(if (hz < 1000) "$hz" else "${hz / 1000}k", Wubz.Dim, 11)
                    OneLine(f("%+.0f", eq[i]).let { if (it == "+0" || it == "-0") "0" else it }, if (eq[i] == 0f) Wubz.Dim else Wubz.AccentText, 11)
                }
            }
        }
    }
}
