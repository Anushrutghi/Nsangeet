package app.wubz.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class Theme(val label: String) { Midnight("Midnight"), Black("Black"), White("White"), Phone("Follow phone") }
enum class Accent(val label: String, val color: Long?) {
    Lime("Lime", 0xFFA3F536), Violet("Violet", 0xFFA78BFA), Sky("Sky", 0xFF38BDF8), Plain("Plain", null)
}
enum class GlassLevel(val label: String) { Off("Off"), Light("Light"), Strong("Strong") }

/** One-tap sounds. */
enum class Effect(val label: String, val speed: Float, val pitch: Float, val bass: Float, val reverb: Float, val spin: Float) {
    Normal("Normal", 1f, 1f, 0f, 0f, 0f),
    Slowed("Slowed + reverb", 0.85f, 0.85f, 2f, 0.45f, 0f),
    Nightcore("Nightcore", 1.25f, 1.25f, 0f, 0f, 0f),
    Bass("Bass boost", 1f, 1f, 9f, 0f, 0f),
    Around("8D", 1f, 1f, 0f, 0.15f, 1f),
}

/** The user's choices, saved as they change. Screens that read one update when it does. */
class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme by choice("theme", Theme.Midnight)
    var accent by choice("accent", Accent.Lime)
    var glass by choice("glass", GlassLevel.Strong)
    var motion by saved("motion", true)
    var textSize by saved("textSize", 1f)

    var name by saved("name", "")
    var compact by saved("compact", false)
    var history by saved("history", true)

    var wifiQuality by choice("wifiQuality", Quality.Best)
    var mobileQuality by choice("mobileQuality", Quality.Normal)
    var even by saved("even", false)
    var crossfade by saved("crossfade", 0f)
    var equalizer by saved("equalizer", List(Fx.BANDS.size) { 0f })

    /** Sound effects for any song; Remix uses them too. */
    var speed by saved("speed", 1f)
    var pitch by saved("pitch", 1f)
    var bass by saved("bass", 0f)
    var reverb by saved("reverb", 0f)
    var spin by saved("spin", 0f)

    var pauseOnUnplug by saved("pauseOnUnplug", true)
    var skipSilence by saved("skipSilence", false)
    var keepGoing by saved("keepGoing", true)

    /** Takes effect the next time the app starts. */
    var cacheMb by saved("cacheMb", 512f)

    var remixSeconds by saved("remixSeconds", 45f)
    var dropSounds by saved("dropSounds", true)

    val fx get() = Fx(equalizer, bass, reverb, spin, even)

    /** Called after any change, so the player can follow. */
    var onChange: (() -> Unit)? = null

    fun apply(preset: Effect) {
        speed = preset.speed
        pitch = preset.pitch
        bass = preset.bass
        reverb = preset.reverb
        spin = preset.spin
    }

    val effect get() = Effect.entries.find {
        it.speed == speed && it.pitch == pitch && it.bass == bass && it.reverb == reverb && it.spin == spin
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

    private fun saved(key: String, default: List<Float>): ReadWriteProperty<Any?, List<Float>> {
        val first = prefs.getString(key, null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == default.size }
        return Saved(first ?: default) { prefs.edit { putString(key, it.joinToString(",")) } }
    }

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
    }
}
