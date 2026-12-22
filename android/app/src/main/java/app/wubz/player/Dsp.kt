package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** How the sound is shaped. The default changes nothing. */
data class Fx(
    /** Decibels for each of [BANDS]. */
    val eq: List<Float> = List(BANDS.size) { 0f },
    /** Extra low bass, in decibels. */
    val bass: Float = 0f,
    /** 0 to 1. */
    val reverb: Float = 0f,
    /** Moves the sound around your head: 0 to 1. */
    val spin: Float = 0f,
    /** Takes the singer out: 0 to 1. Works when the voice is in the middle of a stereo song. */
    val voice: Float = 0f,
    /** Spreads the sound to the sides: 0 to 1. */
    val wide: Float = 0f,
    /** Brings loud and quiet songs to about the same level. */
    val even: Boolean = false,
) {
    val isNeutral get() = eq.all { it == 0f } && bass == 0f && reverb == 0f && spin == 0f && voice == 0f && wide == 0f && !even

    companion object {
        val BANDS = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    }
}

/** A standard second-order filter (RBJ cookbook), one state per channel. */
private class Filter(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    private val z1 = DoubleArray(2)
    private val z2 = DoubleArray(2)

    fun run(x: Double, ch: Int): Double {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }

    companion object {
        fun peak(hz: Double, db: Double, rate: Int): Filter {
            val a = 10.0.pow(db / 40)
            val w = 2 * PI * minOf(hz, rate * 0.45) / rate
            val alpha = sin(w) / 2.8 // Q = 1.4, one octave
            val a0 = 1 + alpha / a
            return Filter((1 + alpha * a) / a0, -2 * cos(w) / a0, (1 - alpha * a) / a0, -2 * cos(w) / a0, (1 - alpha / a) / a0)
        }

        fun lowShelf(hz: Double, db: Double, rate: Int): Filter {
            val a = 10.0.pow(db / 40)
            val w = 2 * PI * hz / rate
            val c = cos(w)
            val k = 2 * sqrt(a) * sin(w) / 2 * sqrt(2.0)
            val a0 = (a + 1) + (a - 1) * c + k
            return Filter(
                a * ((a + 1) - (a - 1) * c + k) / a0, 2 * a * ((a - 1) - (a + 1) * c) / a0, a * ((a + 1) - (a - 1) * c - k) / a0,
                -2 * ((a - 1) + (a + 1) * c) / a0, ((a + 1) + (a - 1) * c - k) / a0,
            )
        }
    }
}

/** A room made of echoes that feed back into themselves (the Freeverb design). */
private class Reverb(rate: Int) {
    private class Echo(size: Int) {
        val line = DoubleArray(size)
        var at = 0
        var soft = 0.0
    }

    private fun lines(sizes: List<Int>, rate: Int) = List(2) { ch -> sizes.map { Echo((it + ch * 23) * rate / 44100 + 1) } }
    private val combs = lines(listOf(1116, 1188, 1277, 1356, 1422, 1491), rate)
    private val passes = lines(listOf(556, 441, 341), rate)

    fun run(x: Double, ch: Int): Double {
        var sum = 0.0
        for (e in combs[ch]) {
            val y = e.line[e.at]
            e.soft = y * 0.75 + e.soft * 0.25
            e.line[e.at] = x + e.soft * 0.84
            e.at = (e.at + 1) % e.line.size
            sum += y
        }
        var y = sum / combs[ch].size
        for (e in passes[ch]) {
            val held = e.line[e.at]
            e.line[e.at] = y + held * 0.5
            y = held - y * 0.5
            e.at = (e.at + 1) % e.line.size
        }
        return y
    }
}

/** Applies [Fx] to interleaved 16-bit sound, one or two channels. */
class SoundShaper(private val rate: Int, private val channels: Int) {
    private var fx = Fx()
    private var filters = emptyList<Filter>()
    private val room = Reverb(rate)
    private var headroom = 1.0
    private var angle = 0.0
    private var level = TARGET
    private var evenGain = 1.0
    private var limit = 1.0
    private val frame = DoubleArray(2)
    private val input = DoubleArray(2)
    private val lowKeep = 1 - exp(-2 * PI * 150 / rate)
    private var low1 = 0.0
    private var low2 = 0.0

    fun set(next: Fx) {
        if (next == fx) return
        fx = next
        filters = buildList {
            if (next.bass != 0f) add(Filter.lowShelf(110.0, next.bass.toDouble(), rate))
            next.eq.forEachIndexed { i, db -> if (db != 0f) add(Filter.peak(Fx.BANDS[i].toDouble(), db.toDouble(), rate)) }
        }
        // Turn everything down a little when boosting, so the limiter has less to do.
        headroom = 10.0.pow(-maxOf(0f, next.bass * 0.5f, (next.eq.maxOrNull() ?: 0f) * 0.5f) / 20.0)
    }

    fun run(pcm: ShortArray, size: Int = pcm.size) {
        if (fx.isNeutral) return
        val release = exp(-1.0 / (rate * 0.15))
        val slow = exp(-1.0 / (rate * 3.0))
        var i = 0
        while (i + channels <= size) {
            var power = 0.0
            for (c in 0 until channels) input[c] = pcm[i + c] / 32768.0
            if (channels == 2 && (fx.voice > 0 || fx.wide > 0)) {
                val mid = (input[0] + input[1]) / 2
                val side = (input[0] - input[1]) / 2 * (1 + fx.wide * 0.9)
                // The bass sits in the middle too, and stays.
                low1 += (mid - low1) * lowKeep
                low2 += (low1 - low2) * lowKeep
                val middle = mid * (1 - fx.voice) + low2 * fx.voice
                input[0] = middle + side
                input[1] = middle - side
            }
            for (c in 0 until channels) {
                var x = input[c]
                power += x * x / channels
                for (f in filters) x = f.run(x, c)
                x *= headroom
                if (fx.reverb > 0) x = x * (1 - fx.reverb * 0.35) + room.run(x, c) * fx.reverb * 0.9
                frame[c] = x
            }
            if (fx.even) {
                // Follow the loudness over seconds, and ignore silence.
                if (power > 1e-6) level = level * slow + power * (1 - slow)
                evenGain = sqrt(TARGET / level).coerceIn(0.4, 2.0)
                for (c in 0 until channels) frame[c] *= evenGain
            }
            if (fx.spin > 0 && channels == 2) {
                angle += 2 * PI * 0.1 / rate // once around every 10 seconds
                if (angle > 2 * PI) angle -= 2 * PI
                val side = sin(angle) * fx.spin * 0.85
                val mid = (frame[0] + frame[1]) / 2
                val turn = (side + 1) * PI / 4
                val keep = 1 - fx.spin * 0.8
                frame[0] = frame[0] * keep + mid * (1 - keep) * cos(turn) * 1.41
                frame[1] = frame[1] * keep + mid * (1 - keep) * sin(turn) * 1.41
            }
            // Limiter: catch peaks at once, let go slowly, so boosts never crackle.
            var peak = 0.0
            for (c in 0 until channels) peak = maxOf(peak, abs(frame[c]))
            limit = 1 - (1 - limit) * release
            if (peak * limit > CEILING) limit = CEILING / peak
            for (c in 0 until channels) pcm[i + c] = (frame[c] * limit * 32767).toInt().coerceIn(-32768, 32767).toShort()
            i += channels
        }
    }

    private companion object {
        const val CEILING = 0.97

        /** Mean power of a song at a comfortable level, about -15 dB. */
        const val TARGET = 0.032
    }
}

/** Splits sound into [BARS] levels from bass to treble, for the moving bars on screen. */
class Levels(private val rate: Int, private val channels: Int, private val publish: (FloatArray) -> Unit) {
    // Each band is the difference between two smoothed copies of the sound.
    private val smooth = DoubleArray(BARS + 1)
    private val amount = DoubleArray(BARS + 1) { 1 - exp(-2 * PI * EDGES[it] / rate) }
    private val energy = DoubleArray(BARS)
    private var frames = 0

    fun read(pcm: ShortArray, size: Int = pcm.size) {
        var i = 0
        while (i + channels <= size) {
            var x = 0.0
            for (c in 0 until channels) x += pcm[i + c] / 32768.0 / channels
            for (b in 0..BARS) smooth[b] += (x - smooth[b]) * amount[b]
            for (b in 0 until BARS) (smooth[b + 1] - smooth[b]).let { energy[b] += it * it }
            i += channels
            if (++frames >= rate / 30) flush()
        }
    }

    private fun flush() {
        publish(FloatArray(BARS) { b ->
            val db = 10 * log10(energy[b] / frames + 1e-9)
            ((db + 48) / 38).toFloat().coerceIn(0f, 1f)
        })
        energy.fill(0.0)
        frames = 0
    }

    companion object {
        const val BARS = 7
        private val EDGES = listOf(40.0, 90.0, 180.0, 400.0, 900.0, 2200.0, 5500.0, 13000.0)
    }
}
