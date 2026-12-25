package app.wubz.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import org.json.JSONArray
import org.json.JSONObject

enum class Theme(val label: String) { Midnight("Midnight"), Black("Black"), White("White"), Phone("Follow phone") }
enum class Accent(val label: String, val color: Long?) {
    Lime("Lime", 0xFFA3F536), Violet("Violet", 0xFFA78BFA), Sky("Sky", 0xFF38BDF8), Plain("Plain", null)
}
enum class GlassLevel(val label: String) { Off("Off"), Light("Light"), Strong("Strong") }

private val FLAT = List(Fx.BANDS.size) { 0f }

/** How a song sounds. There is one for every song, and songs can have their own. */
data class Sound(
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val bass: Float = 0f,
    val reverb: Float = 0f,
    val spin: Float = 0f,
    val voice: Float = 0f,
    val wide: Float = 0f,
    val equalizer: List<Float> = FLAT,
    val tape: Float = 0f,
    val radio: Float = 0f,
    val water: Float = 0f,
    /** Seconds for one round of [spin]. */
    val turn: Float = 10f,
    /** How much of its [Effect] is used: 0 to 1. */
    val strength: Float = 1f,
    /** How many times the song plays before the next one. */
    val times: Int = 1,
) {
    fun toJson(): JSONObject = JSONObject().put("version", VERSION)
        .put("speed", speed.toDouble()).put("pitch", pitch.toDouble()).put("bass", bass.toDouble()).put("reverb", reverb.toDouble())
        .put("spin", spin.toDouble()).put("voice", voice.toDouble()).put("wide", wide.toDouble()).put("times", times)
        .put("tape", tape.toDouble()).put("radio", radio.toDouble()).put("water", water.toDouble()).put("turn", turn.toDouble()).put("strength", strength.toDouble())
        .put("equalizer", JSONArray(equalizer.map { it.toDouble() }))

    companion object {
        fun fromJson(o: JSONObject): Sound {
            fun n(key: String, range: ClosedFloatingPointRange<Float>, default: Float = 0f) =
                o.optDouble(key, default.toDouble()).toFloat().let { if (it.isNaN()) default else it.coerceIn(range) }
            val eq = o.optJSONArray("equalizer")?.let { a -> List(a.length()) { a.optDouble(it, 0.0).toFloat().coerceIn(-12f, 12f) } }
            // Before 0.6.2 three effects were only a setting of the equalizer.
            val old = OLD_CURVES[eq]
            val sound = Sound(
                n("speed", 0.5f..2f, 1f), n("pitch", 0.5f..1.5f, 1f), n("bass", 0f..12f), n("reverb", 0f..1f), n("spin", 0f..1f),
                n("voice", 0f..1f), n("wide", 0f..1f), eq?.takeIf { it.size == FLAT.size && old == null } ?: FLAT,
                if (old == "tape") 1f else n("tape", 0f..1f), if (old == "radio") 1f else n("radio", 0f..1f), if (old == "water") 1f else n("water", 0f..1f),
                n("turn", 4f..20f, 10f), n("strength", 0f..1f, 1f), o.optInt("times", 1).coerceIn(1, 10),
            )
            return if (o.optInt("version", 1) < VERSION) sound.renewed() else sound
        }

        /** 2: the presets and effects were made anew after 0.6.2. */
        private const val VERSION = 2

        /** A preset or effect from before is still that one, as it is now. What the user made stays. */
        private fun Sound.renewed(): Sound {
            val preset = OLD_PRESETS[equalizer]
            val bands = EQ_PRESETS.find { it.second == preset }?.first ?: equalizer
            val alone = copy(equalizer = FLAT, turn = 10f, times = 1)
            val now = Effect.entries.find { it.at(strength, it.before) == alone }?.at(strength) ?: this
            return now.copy(equalizer = bands, turn = turn, times = times)
        }
    }
}

private val OLD_CURVES: Map<List<Float>?, String> = mapOf(
    listOf(0f, 2f, 3f, 2f, 1f, 0f, -2f, -5f, -9f, -12f) to "tape",
    listOf(3f, 4f, 3f, 0f, -5f, -10f, -12f, -12f, -12f, -12f) to "water",
    listOf(-12f, -12f, -11f, -5f, 2f, 5f, 4f, -2f, -11f, -12f) to "radio",
)

/** The ready equalizers up to 0.6.2. */
private val OLD_PRESETS: Map<List<Float>, String> = mapOf(
    listOf(5f, 5f, 4f, 2f, 0f, 0f, 2f, 3f, 4f, 4f) to "Rock",
    listOf(-1f, 0f, 2f, 4f, 4f, 3f, 1f, 0f, -1f, -1f) to "Pop",
    listOf(-2f, -1f, 0f, 2f, 4f, 4f, 4f, 3f, 1f, 0f) to "Vocal",
    listOf(6f, 6f, 5f, 3f, 0f, 0f, 1f, 0f, 1f, 2f) to "Hip-hop",
    listOf(6f, 5f, 3f, 0f, -2f, 1f, 1f, 3f, 5f, 6f) to "Electronic",
    listOf(3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 3f, 2f) to "Acoustic",
    listOf(9f, 8f, 6f, 3f, 0f, 0f, 0f, 0f, 0f, 0f) to "Deep bass",
    listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f) to "Bright",
    listOf(-4f, -3f, -1f, 1f, 3f, 3f, 2f, 0f, -2f, -4f) to "Late night",
)

/** An equalizer that the user made and named. */
data class OwnEq(val name: String, val bands: List<Float>)

/** One-tap sounds. They leave your equalizer alone. */
enum class Effect(val label: String, val sound: Sound, /** How it was up to 0.6.2. */ val before: Sound = sound) {
    Normal("Normal", Sound()),
    Slowed("Slowed + reverb", Sound(0.85f, 0.85f, 4f, 0.5f), Sound(0.85f, 0.85f, 2f, 0.45f)),
    Nightcore("Nightcore", Sound(1.25f, 1.25f, 3f, wide = 0.25f), Sound(1.25f, 1.25f)),
    Bass("Bass boost", Sound(bass = 9f)),
    Around("8D", Sound(bass = 4f, reverb = 0.2f, spin = 1f), Sound(reverb = 0.15f, spin = 1f)),
    Karaoke("Karaoke", Sound(voice = 1f)),
    Hall("Concert hall", Sound(bass = 3f, reverb = 0.7f, wide = 0.4f), Sound(reverb = 0.6f, wide = 0.5f)),
    LoFi("Lo-fi", Sound(0.95f, 0.95f, 3f, 0.15f, tape = 1f)),
    Underwater("Underwater", Sound(reverb = 0.3f, water = 1f), Sound(reverb = 0.35f, water = 1f)),
    Radio("Old radio", Sound(radio = 1f)),
    Deep("Deep voice", Sound(pitch = 0.8f)),
    High("High voice", Sound(pitch = 1.3f));

    /** This effect, [part] of the way from the plain song. */
    fun at(part: Float, sound: Sound = this.sound): Sound {
        if (this == Normal) return sound
        fun near(plain: Float, full: Float) = Math.round((plain + (full - plain) * part) * 100) / 100f
        return sound.run {
            Sound(
                near(1f, speed), near(1f, pitch), near(0f, bass), near(0f, reverb), near(0f, spin), near(0f, voice), near(0f, wide),
                tape = near(0f, tape), radio = near(0f, radio), water = near(0f, water), strength = part,
            )
        }
    }
}

/** The user's choices, saved as they change. Screens that read one update when it does. */
class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme by choice("theme", Theme.Phone)
    var accent by choice("accent", Accent.Lime)

    /** The ready color of the home screen icon, and of the logo unless it has colors of your own. */
    var icon by choice("icon", LogoColor.Silver)
        private set
    var ownLogo by saved("ownLogo", false)
    private var logoFrom by saved("logoFrom", -1f)
    private var logoTo by saved("logoTo", -1f)

    /** Your own two colors; the ready ones until you pick. */
    var ownFrom: Int
        get() = if (logoFrom < 0f) icon.from else logoFrom.toInt()
        set(v) { logoFrom = v.toFloat() }
    var ownTo: Int
        get() = if (logoTo < 0f) icon.to else logoTo.toInt()
        set(v) { logoTo = v.toFloat() }

    val logo get() = if (ownLogo) LogoLook(ownFrom, ownTo) else LogoLook(icon.from, icon.to)

    fun pickLogo(color: LogoColor) {
        icon = color
        ownLogo = false
    }

    /** Live blur is too much for a weak phone, so there it starts off. A choice made here always counts. */
    var glass by choice("glass", if (isWeak(context)) GlassLevel.Off else GlassLevel.Strong)
    var motion by saved("motion", true)
    var textSize by saved("textSize", 1f)

    var name by saved("name", "")
    var compact by saved("compact", false)
    var history by saved("history", true)

    var wifiQuality by choice("wifiQuality", Quality.Best)
    var mobileQuality by choice("mobileQuality", Quality.Normal)
    var even by saved("even", false)
    var crossfade by saved("crossfade", 0f)

    // ---------- sound: the same for every song, unless a song has its own ----------

    private var general by mutableStateOf(readGeneral())
    var songSounds by mutableStateOf(readSongs())
        private set
    private var songId by mutableStateOf<String?>(null)

    var sound: Sound
        get() = songSounds[songId] ?: general
        set(value) {
            if (value == sound) return
            val id = songId
            if (id != null && id in songSounds) {
                songSounds = songSounds + (id to value)
                saveSongs()
            } else {
                general = value
                prefs.edit { putString("sound", value.toJson().toString()) }
            }
            onChange?.invoke()
        }

    /** Whether the playing song has a sound of its own. */
    var onlyThisSong: Boolean
        get() = songId in songSounds
        set(on) {
            val id = songId ?: return
            songSounds = if (on) songSounds + (id to sound) else songSounds - id
            saveSongs()
            onChange?.invoke()
        }

    /** Another song starts: use its sound. Playing it more times was for the last one. */
    fun nowPlaying(id: String?) {
        if (id == songId) return
        songId = id
        if (general.times != 1) general = general.copy(times = 1)
    }

    /** Adds sounds from a backup, keeping those already here. */
    fun addSongSounds(more: Map<String, Sound>) {
        songSounds = more + songSounds
        saveSongs()
        onChange?.invoke()
    }

    /** By song: seconds its lyrics were moved by hand. */
    var nudges by mutableStateOf(runCatching { nudgesFromJson(JSONObject(prefs.getString("nudges", null) ?: "{}")) }.getOrDefault(emptyMap()))
        private set

    /** Moves a song's lyrics: later if more than 0. */
    fun nudge(id: String, seconds: Double) = saveNudges(nudges + (id to seconds))

    /** Adds those of a backup, keeping what is here. */
    fun addNudges(more: Map<String, Double>) = saveNudges(more + nudges)

    private fun saveNudges(all: Map<String, Double>) {
        nudges = all.mapValues { (_, v) -> Math.round(v.coerceIn(-MOST_NUDGE, MOST_NUDGE) * 10) / 10.0 }.filterValues { it != 0.0 }
        prefs.edit { putString("nudges", JSONObject(nudges).toString()) }
    }

    /** Off: songs sound as they were made, and what was chosen waits. */
    var effectsOn by saved("effectsOn", true)

    /** What is heard. With effects off, a speed that came with an effect goes too, and one you chose stays. */
    var speed: Float
        get() = sound.speed.let { if (!effectsOn && effect?.sound?.speed.let { s -> s != null && s != 1f }) 1f else it }
        set(v) { sound = sound.copy(speed = v) }
    var pitch: Float
        get() = if (effectsOn) sound.pitch else 1f
        set(v) { sound = sound.copy(pitch = v) }

    /** While held, songs sound as they were made. */
    var original by mutableStateOf(false)
        private set

    fun hearOriginal(on: Boolean) {
        original = on
        onChange?.invoke()
    }

    private fun saveSongs() = prefs.edit { putString("songSounds", soundsToJson(songSounds).toString()) }

    private fun readSongs() = runCatching { soundsFromJson(JSONObject(prefs.getString("songSounds", null) ?: "{}")) }.getOrDefault(emptyMap())

    private fun readGeneral(): Sound {
        prefs.getString("sound", null)?.let { text -> runCatching { return Sound.fromJson(JSONObject(text)).copy(times = 1) } }
        // Before 0.5 each part was saved alone, and the equalizer had 5 bands.
        val old = prefs.getString("equalizer", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }.orEmpty()
        return Sound(
            prefs.getFloat("speed", 1f), prefs.getFloat("pitch", 1f), prefs.getFloat("bass", 0f), prefs.getFloat("reverb", 0f), prefs.getFloat("spin", 0f),
            equalizer = if (old.size == 5) listOf(0, 0, 1, 1, 2, 2, 3, 3, 4, 4).map { old[it] } else FLAT,
        )
    }

    var pauseOnUnplug by saved("pauseOnUnplug", true)
    var skipSilence by saved("skipSilence", false)
    var keepGoing by saved("keepGoing", true)

    /** Takes effect the next time the app starts. */
    var cacheMb by saved("cacheMb", 512f)

    var remixSeconds by saved("remixSeconds", 45f)
    var dropSounds by saved("dropSounds", true)

    val fx get() = sound.run { if (original || !effectsOn) Fx(even = even) else Fx(equalizer, bass, reverb, spin, voice, wide, even, tape, radio, water, turn) }

    /** Called after any change, so the player can follow. */
    var onChange: (() -> Unit)? = null

    fun apply(preset: Effect, part: Float = 1f) {
        val now = sound
        sound = preset.at(part).copy(equalizer = now.equalizer, turn = now.turn, times = now.times)
        if (!effectsOn) effectsOn = true
    }

    val effect: Effect?
        get() {
            val now = sound.copy(equalizer = FLAT, turn = 10f, times = 1)
            return Effect.entries.find { it.at(now.strength) == now }
        }

    /** Equalizers the user saved, newest last. */
    var ownEqs by mutableStateOf(runCatching { eqsFromJson(JSONArray(prefs.getString("ownEqs", null) ?: "[]")) }.getOrDefault(emptyList()))
        private set

    /** Saves the equalizer as it is now. The same name again replaces the old one. */
    fun saveEq(name: String) {
        val clean = name.trim().take(24)
        if (clean.isNotEmpty()) keepEqs(ownEqs.filter { it.name != clean } + OwnEq(clean, sound.equalizer))
    }

    fun removeEq(name: String) = keepEqs(ownEqs.filter { it.name != name })

    /** Adds those of a backup, keeping what is here. */
    fun addEqs(more: List<OwnEq>) = keepEqs((ownEqs + more).distinctBy { it.name })

    private fun keepEqs(all: List<OwnEq>) {
        ownEqs = all.takeLast(30)
        prefs.edit { putString("ownEqs", eqsToJson(ownEqs).toString()) }
    }

    private inline fun <reified E : Enum<E>> choice(key: String, default: E): ReadWriteProperty<Any?, E> {
        val first = prefs.getString(key, null)?.let { name -> enumValues<E>().find { it.name == name } } ?: default
        return Saved(first) { v -> prefs.edit { putString(key, v.name) } }
    }

    private fun saved(key: String, default: String): ReadWriteProperty<Any?, String> =
        Saved(prefs.getString(key, default) ?: default) { prefs.edit { putString(key, it) } }

    private fun saved(key: String, default: Boolean): ReadWriteProperty<Any?, Boolean> =
        Saved(prefs.getBoolean(key, default)) { prefs.edit { putBoolean(key, it) } }

    private fun saved(key: String, default: Float): ReadWriteProperty<Any?, Float> =
        Saved(prefs.getFloat(key, default)) { prefs.edit { putFloat(key, it) } }

    private inner class Saved<T>(first: T, private val save: (T) -> Unit) : ReadWriteProperty<Any?, T> {
        private var value by mutableStateOf(first)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            this.value = value
            save(value)
            onChange?.invoke()
        }
    }

    companion object {
        @Volatile
        private var instance: Settings? = null

        fun get(context: Context): Settings = instance ?: synchronized(this) {
            instance ?: Settings(context.applicationContext).also { instance = it }
        }

        private const val MOST_NUDGE = 60.0

        fun nudgesFromJson(o: JSONObject): Map<String, Double> =
            o.keys().asSequence().map { it to o.optDouble(it, 0.0) }.filter { (_, v) -> v.isFinite() && kotlin.math.abs(v) <= MOST_NUDGE }.toMap()

        fun eqsToJson(eqs: List<OwnEq>) = JSONArray(eqs.map { e -> JSONObject().put("name", e.name).put("bands", JSONArray(e.bands.map { it.toDouble() })) })

        fun eqsFromJson(a: JSONArray): List<OwnEq> = List(a.length()) { a.optJSONObject(it) }.filterNotNull().mapNotNull { o ->
            val bands = o.optJSONArray("bands") ?: return@mapNotNull null
            val name = o.optString("name").trim().take(24)
            if (name.isEmpty() || bands.length() != FLAT.size) return@mapNotNull null
            OwnEq(name, List(FLAT.size) { i -> bands.optDouble(i, 0.0).toFloat().let { if (it.isNaN()) 0f else it.coerceIn(-12f, 12f) } })
        }

        fun soundsToJson(sounds: Map<String, Sound>) = JSONObject().apply { sounds.forEach { (id, sound) -> put(id, sound.toJson()) } }

        fun soundsFromJson(o: JSONObject): Map<String, Sound> =
            o.keys().asSequence().mapNotNull { id -> o.optJSONObject(id)?.let { id to Sound.fromJson(it) } }.toMap()
    }
}
