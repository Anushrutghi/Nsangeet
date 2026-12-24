package app.wubz.player

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun <T> Choice(label: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    Column(Modifier.padding(vertical = 8.dp)) {
        OneLine(label, size = 16, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
        Chips { for ((v, name) in options) Pill(name, v == value) { onPick(v) } }
    }
}

@Composable
fun Toggle(label: String, on: Boolean, note: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(16.dp, 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Wubz.Text, fontSize = 16.sp)
            if (note != null) Text(note, color = Wubz.Dim, fontSize = 13.sp)
        }
        Switch(
            on, onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Wubz.OnAccent, checkedTrackColor = Wubz.Highlight, checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = Wubz.Dim, uncheckedTrackColor = Wubz.Raised, uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun Amount(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            OneLine(label, size = 16)
            OneLine(shown, Wubz.Dim, 14)
        }
        Line(value, onChange, range, label)
    }
}

fun f(pattern: String, value: Float) = String.format(Locale.ROOT, pattern, value)

/** Rounds to a step, so a slider can land exactly on "normal". */
fun Float.step(size: Float) = Math.round(this / size) * size

@Composable
fun SettingsScreen(model: AppModel, onBack: () -> Unit) {
    val s = model.settings
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onClick = onBack)
            Text("Settings", color = Wubz.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }

        Heading("You")
        Field(s.name, { s.name = it.take(30) }, "Your name", Modifier.padding(horizontal = 16.dp))
        Hint("Used in the greeting. Stays on this phone.")

        Heading("Playback")
        Amount("Crossfade", s.crossfade, 0f..12f, if (s.crossfade == 0f) "Off" else f("%.0f s", s.crossfade)) { s.crossfade = it.step(1f) }
        Toggle("Autoplay", s.keepGoing, "Keeps going with similar songs when a list ends") { s.keepGoing = it }
        SpeedChoice(s)
        SleepTimer()
        Toggle("Skip silence", s.skipSilence) { s.skipSilence = it }
        Choice("Remix: time per song", listOf(30f to "30 s", 45f to "45 s", 60f to "60 s", 90f to "90 s"), s.remixSeconds) { s.remixSeconds = it }
        Toggle("Remix: drop sounds", s.dropSounds) { s.dropSounds = it }

        Heading("Sound")
        val qualities = Quality.entries.map { it to it.label }
        Choice("Quality on Wi-Fi", qualities, s.wifiQuality) { s.wifiQuality = it }
        Choice("Quality on mobile data", qualities, s.mobileQuality) { s.mobileQuality = it }
        Hint("A new quality starts with the next song.")
        SoundPanel(s)
        Toggle("Even volume", s.even, "Loud and quiet songs play at about the same level") { s.even = it }
        val speaker by Extras.speaker.collectAsStateWithLifecycle()
        val speakers = rememberSpeakers(context)
        Choice("Play on", listOf<Pair<Int?, String>>(null to "Automatic") + speakers, speaker) { Extras.speaker.value = it }
        Toggle("Pause when headphones disconnect", s.pauseOnUnplug) { s.pauseOnUnplug = it }

        Heading("Look")
        Choice("Theme", Theme.entries.map { it to it.label }, s.theme) { s.theme = it }
        Choice("Accent color", Accent.entries.map { it to it.label }, s.accent) { s.accent = it }
        LogoChoice(model)
        Choice("Glass", GlassLevel.entries.map { it to it.label }, s.glass) { s.glass = it }
        Choice("Text size", listOf(0.9f to "Small", 1f to "Normal", 1.15f to "Large", 1.3f to "Largest"), s.textSize) { s.textSize = it }
        Toggle("Compact lists", s.compact, "Fits more songs on the screen") { s.compact = it }
        Toggle("Animations", s.motion) { s.motion = it }

        Heading("Connected services")
        val open = LocalSongs.current.open
        About("YouTube", "Plays songs and finds more of them")
        About("Spotify", "Paste a public playlist link and it becomes your own playlist", "Import") { open(Page.Import) }

        Heading("Privacy and data")
        Toggle("Keep listening history", s.history, "Used for Continue listening and Made for you") { s.history = it }
        Storage(model, context)

        Heading("About")
        About("WUBZ ${model.version}", model.update?.let { "Version $it is ready" } ?: "Music. Unlimited. Made by Anushrut Ghimire.", if (model.update != null) "Update" else "Check for updates") {
            if (model.update != null) model.offering = true else model.checkForUpdate(tell = true)
        }
        fun visit(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
        About("Source code", "WUBZ on GitHub", "Open") { visit("https://github.com/Anushrutghi/Nsangeet") }
        val problem by produceState<String?>(null) { value = withContext(Dispatchers.IO) { runCatching { Problems.last(context) }.getOrNull() } }
        problem?.let { text -> About("WUBZ closed by itself", "The last time is written down on this phone. Nothing is sent unless you share it.", "Share") { share(context, "WUBZ problem", text) } }
        About("Your data", "WUBZ has no accounts and no tracking of its own. Songs come from YouTube, and lyrics from LRCLIB.", "Website") { visit(SITE) }
        Box(Modifier.padding(bottom = LocalBottomSpace.current))
    }
}

/** The logo's colors: ready ones, or any two. */
@Composable
private fun LogoChoice(model: AppModel) {
    val s = model.settings
    var second by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Logo(s.logo, Modifier.size(52.dp))
        Text("Logo color", Modifier.weight(1f), Wubz.Text, fontSize = 16.sp)
        Pill("Play opening") { model.playOpening = true }
    }
    Chips {
        for (c in LogoColor.entries) Pill(c.name, !s.ownLogo && s.icon == c) { s.pickLogo(c) }
        Pill("Your own", s.ownLogo) { s.ownLogo = true }
    }
    if (s.ownLogo) {
        Choice("Your own colors", listOf(false to "First", true to "Second"), second) { second = it }
        // Kept here while you pick: a gray has no color of its own to read back.
        val hsv = remember(second) { FloatArray(3).also { android.graphics.Color.colorToHSV(if (second) s.ownTo else s.ownFrom, it) }.toList().toMutableStateList() }
        fun set(i: Int, v: Float) {
            hsv[i] = v
            val color = android.graphics.Color.HSVToColor(hsv.toFloatArray()) and 0xFFFFFF
            if (second) s.ownTo = color else s.ownFrom = color
        }
        Amount("Color", hsv[0], 0f..360f, f("%.0f°", hsv[0])) { set(0, it) }
        Amount("Strength", hsv[1], 0f..1f, f("%.0f%%", hsv[1] * 100)) { set(1, it) }
        Amount("Brightness", hsv[2], 0f..1f, f("%.0f%%", hsv[2] * 100)) { set(2, it) }
        Hint("These show inside WUBZ. The home screen icon keeps the ready color you picked last.")
    } else {
        Hint("The home screen icon changes when you leave WUBZ and no music is playing.")
    }
}

@Composable
fun Hint(text: String) = Text(text, Modifier.padding(16.dp, 6.dp, 16.dp, 8.dp), Wubz.Dim, fontSize = 13.sp)

@Composable
private fun About(title: String, note: String, action: String? = null, onClick: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Wubz.Text, fontSize = 16.sp)
            Text(note, color = Wubz.Dim, fontSize = 13.sp, lineHeight = 18.sp)
        }
        if (action != null) Pill(action, onClick = onClick)
    }
}

@Composable
fun SpeedChoice(s: Settings) =
    Choice("Speed", listOf(0.75f to "0.75×", 1f to "1×", 1.25f to "1.25×", 1.5f to "1.5×", 2f to "2×"), s.speed) { s.speed = it }

@Composable
fun SleepTimer() {
    val at by Extras.sleepAt.collectAsStateWithLifecycle()
    val left = at?.let { ((it - SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1) }
    Choice(
        if (left == null) "Sleep timer" else "Sleep timer: stops in $left min",
        listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "1 hour", 90 to "1½ hours"),
        if (at == null) 0 else Extras.sleepFor,
    ) {
        Extras.sleepFor = it
        Extras.sleepAt.value = if (it == 0) null else SystemClock.elapsedRealtime() + it * 60_000L
    }
}

@Composable
private fun Storage(model: AppModel, context: Context) {
    val s = model.settings
    val scope = rememberCoroutineScope()
    val cache = remember { SongCache.get(context) }
    var used by remember { mutableIntStateOf(cache.sizeMb) }
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { it.write(model.backup().toByteArray()) } }
            }.isSuccess
            say(if (ok) "Backup saved" else "Couldn’t save the backup")
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                model.restore(text)
            }.isSuccess
            say(if (ok) "Backup restored" else "That file isn’t a WUBZ backup")
        }
    }
    Choice(
        "Space for played songs", listOf(256f to "256 MB", 512f to "512 MB", 1024f to "1 GB", 2048f to "2 GB"), s.cacheMb,
    ) { s.cacheMb = it }
    Text(
        "Songs you played stay on the phone and replay without data. A new size starts when WUBZ next opens. Backups move your likes and playlists between this app and the website.",
        Modifier.padding(16.dp, 0.dp, 16.dp, 8.dp), Wubz.Dim, fontSize = 13.sp,
    )
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(10.dp)) {
        Pill("Clear played songs ($used MB)") {
            scope.launch {
                withContext(Dispatchers.IO) { cache.clear() }
                used = cache.sizeMb
            }
        }
        Pill(if (confirm) "Tap again to clear your history" else "Clear history") {
            if (confirm) model.store.clearRecents()
            confirm = !confirm
        }
        Pill("Back up") { save.launch("wubz-backup.json") }
        Pill("Restore a backup") { load.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
    }
}

/** Speakers that are connected now, updated as they come and go. */
@Composable
private fun rememberSpeakers(context: Context): List<Pair<Int?, String>> {
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var list by remember { mutableStateOf(speakers(audio)) }
    DisposableEffect(audio) {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { list = speakers(audio) }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                if (removed.any { it.id == Extras.speaker.value }) Extras.speaker.value = null
                list = speakers(audio)
            }
        }
        audio.registerAudioDeviceCallback(callback, null)
        onDispose { audio.unregisterAudioDeviceCallback(callback) }
    }
    return list
}

private fun speakers(audio: AudioManager): List<Pair<Int?, String>> =
    audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { d ->
        val name = when (d.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headphones"
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB: ${d.productName}"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, BLE_HEADSET, BLE_SPEAKER -> d.productName.toString()
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            else -> null
        }
        name?.let { d.id to it }
    }.distinctBy { it.second }

// Named in AudioDeviceInfo only from Android 12.
private const val BLE_HEADSET = 26
private const val BLE_SPEAKER = 27
