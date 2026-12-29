package app.wubz.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Splits a piece of sound into its pitches and back. [size] is a power of two. */
internal class Fourier(private val size: Int) {
    private val cosines = DoubleArray(size / 2) { cos(2 * PI * it / size) }
    private val sines = DoubleArray(size / 2) { sin(2 * PI * it / size) }
    private val places = IntArray(size) { Integer.reverse(it) ushr (32 - Integer.numberOfTrailingZeros(size)) }

    /** Swap [re] and [im] to go back; the result is then [size] times too large. */
    fun run(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until size) {
            val j = places[i]
            if (j > i) {
                val a = re[i]; re[i] = re[j]; re[j] = a
                val b = im[i]; im[i] = im[j]; im[j] = b
            }
        }
        var half = 1
        while (half < size) {
            val stride = size / (half * 2)
            var from = 0
            while (from < size) {
                for (k in 0 until half) {
                    val c = cosines[k * stride]
                    val s = sines[k * stride]
                    val i = from + k
                    val j = i + half
                    val x = re[j] * c + im[j] * s
                    val y = im[j] * c - re[j] * s
                    re[j] = re[i] - x
                    im[j] = im[i] - y
                    re[i] += x
                    im[i] += y
                }
                from += half * 2
            }
            half *= 2
        }
    }
}

/**
 * Takes the singer out of a song. Where a [VoiceMap] says what is voice, exactly that goes. Until there is one, it
 * makes a guess that works for stereo songs. Singers are mixed into the middle, so for every pitch this works out
 * how much of it both ears share, and removes that part only. It leaves the low bass, and drums: a drum is short
 * and has all pitches at once, while a voice holds a few.
 */
internal class VoiceRemover(private val rate: Int, private val onMono: (Boolean) -> Unit) {
    private val fourier = Fourier(SIZE)
    private val window = DoubleArray(SIZE) { sin(PI * (it + 0.5) / SIZE) }
    private val input = Array(2) { DoubleArray(SIZE) }
    private val output = Array(2) { DoubleArray(SIZE) }
    private val re = DoubleArray(SIZE)
    private val im = DoubleArray(SIZE)
    private var filled = 0

    // For every pitch: how much is shared, how much differs, and how loud the middle was lately.
    private val shared = DoubleArray(BINS)
    private val apart = DoubleArray(BINS)
    private val middle = DoubleArray(BINS)
    private val past = Array(PAST) { FloatArray(BINS) }
    private var turn = 0
    private val sorted = FloatArray(maxOf(PAST, NEAR))

    /** Which pitches a voice can have. */
    private val sung = DoubleArray(BINS) {
        val hz = it.toDouble() * rate / SIZE
        when {
            hz < 200 -> ((hz - 110) / 90).coerceIn(0.0, 1.0)
            hz > 8000 -> 1 - ((hz - 8000) / 6000).coerceIn(0.0, 1.0) * 0.5
            else -> 1.0
        }
    }

    private var ready = 0
    private var mix = 0.0
    private val fade = 1.0 / (rate * 0.03)
    private var allShared = 0.0
    private var allApart = 0.0
    private val memory = 1 - STEP / (rate * 3.0)
    private val sure = rate * 2 / STEP
    private var frames = 0
    private var mono: Boolean? = null

    /** What is known about this song, and which of its sounds comes next: counted from the start of the song. */
    var map: VoiceMap? = null
    var place = 0L
    private val row = FloatArray(VoiceMap.WIDTH)
    /** For every pitch, the part that is voice. It stays when the map ends, to fade out from. */
    private val voice = DoubleArray(BINS)
    /** 0: all is a guess; 1: all comes from the map. */
    private var known = 0.0
    private var first = true

    val busy get() = mix > 0.0

    /** A song that starts without its singer: no moment with the voice first. */
    fun startAtOnce() { mix = 1.0 }

    fun run(l: DoubleArray, r: DoubleArray, n: Int, amount: Double, on: Boolean) {
        val up = if (!on) -fade else if (ready >= SIZE) fade else 0.0
        if (ready < SIZE) ready += n
        for (k in 0 until n) {
            val a = l[k]
            val b = r[k]
            input[0][SIZE - STEP + filled] = a
            input[1][SIZE - STEP + filled] = b
            val x = output[0][filled]
            val y = output[1][filled]
            if (++filled == STEP) {
                filled = 0
                look((place + k + 1 - SIZE / 2) / rate.toDouble())
                piece(amount)
            }
            if (up != 0.0) mix = (mix + up).coerceIn(0.0, 1.0)
            l[k] = a + (x - a) * mix
            r[k] = b + (y - b) * mix
        }
    }

    /** Finds out what is voice at this time of the song. */
    private fun look(seconds: Double) {
        if (map?.read(seconds, row) == true) {
            known = if (first) 1.0 else minOf(1.0, known + BLEND)
            var top = 0f
            for (k in TOP until VoiceMap.WIDTH) top += row[k]
            top /= VoiceMap.WIDTH - TOP
            for (i in 0 until BINS) {
                val at = i.toDouble() * rate / SIZE / VoiceMap.PITCH
                val k = at.toInt()
                // The network hears up to 11 kHz. Breath and S sounds go on above that.
                val v = if (k >= TOP) top.toDouble() else row[k] + (row[k + 1] - row[k]) * (at - k)
                // A little more than it says: a trace of voice is heard sooner than a gap in the music.
                voice[i] = 1 - (1 - v).pow(1.8)
            }
        } else known = maxOf(0.0, known - BLEND)
        first = false
    }

    private fun piece(amount: Double) {
        // Both ears go through at once, one as the real and one as the imaginary part.
        for (i in 0 until SIZE) {
            re[i] = input[0][i] * window[i]
            im[i] = input[1][i] * window[i]
        }
        fourier.run(re, im)
        val newest = past[turn]
        turn = (turn + 1) % PAST
        var sumShared = 0.0
        var sumApart = 0.0
        for (i in 0 until BINS) {
            val j = (SIZE - i) and (SIZE - 1)
            val lr = (re[i] + re[j]) / 2
            val li = (im[i] - im[j]) / 2
            val rr = (im[i] + im[j]) / 2
            val ri = (re[j] - re[i]) / 2
            val s = (lr + rr) * (lr + rr) + (li + ri) * (li + ri)
            val d = (lr - rr) * (lr - rr) + (li - ri) * (li - ri)
            shared[i] = shared[i] * 0.65 + s * 0.35
            apart[i] = apart[i] * 0.65 + d * 0.35
            sumShared += s
            sumApart += d
            newest[i] = sqrt(s).toFloat()
        }
        val strength = amount * stereo(sumShared, sumApart) * (1 - known)
        for (i in 0 until BINS) {
            val s = shared[i] + (if (i > 0) shared[i - 1] else 0.0) * 0.5 + (if (i < BINS - 1) shared[i + 1] else 0.0) * 0.5
            val d = apart[i] + (if (i > 0) apart[i - 1] else 0.0) * 0.5 + (if (i < BINS - 1) apart[i + 1] else 0.0) * 0.5
            // Not more than it is sure of: taking more hurts the music sooner than it helps.
            middle[i] = if (s <= 1e-12) 0.0 else (1 - sqrt(d / s)).coerceIn(0.0, 1.0)
        }
        var drum = 0.0
        for (i in 0 until BINS) {
            var take = strength * sung[i] * middle[i]
            // Neighbours are much alike, and this is the slow part: every other one is enough.
            if (i and 1 == 0) drum = if (take > 0.001) drum(newest, i) else 0.0
            take *= 1 - drum
            val j = (SIZE - i) and (SIZE - 1)
            val lr = (re[i] + re[j]) / 2
            val li = (im[i] - im[j]) / 2
            val rr = (im[i] + im[j]) / 2
            val ri = (re[j] - re[i]) / 2
            val cr = (lr + rr) / 2 * take
            val ci = (li + ri) / 2 * take
            // Where nearly everything is voice, what is left at the sides is its echo.
            val rest = (1 - 0.6 * take * middle[i]) * (1 - amount * known * voice[i])
            val lr2 = (lr - cr) * rest
            val li2 = (li - ci) * rest
            val rr2 = (rr - cr) * rest
            val ri2 = (ri - ci) * rest
            re[i] = lr2 - ri2
            im[i] = li2 + rr2
            re[j] = lr2 + ri2
            im[j] = rr2 - li2
        }
        fourier.run(im, re)
        for (ch in 0..1) {
            val from = if (ch == 0) re else im
            val out = output[ch]
            out.copyInto(out, 0, STEP, SIZE)
            out.fill(0.0, SIZE - STEP, SIZE)
            for (i in 0 until SIZE) out[i] += from[i] * window[i] / (SIZE * 2.0)
            input[ch].copyInto(input[ch], 0, STEP, SIZE)
        }
    }

    /** How much a pitch belongs to a drum: 0 to 1. */
    private fun drum(newest: FloatArray, i: Int): Double {
        for (p in 0 until PAST) sorted[p] = past[p][i]
        val held = median(PAST)
        val from = (i - NEAR / 2).coerceIn(0, BINS - NEAR)
        for (p in 0 until NEAR) sorted[p] = newest[from + p]
        val broad = median(NEAR)
        val h = held.toDouble() * held * 6
        val b = broad.toDouble() * broad
        return if (h + b < 1e-12) 0.0 else b / (h + b)
    }

    private fun median(n: Int): Float {
        for (i in 1 until n) {
            val x = sorted[i]
            var j = i - 1
            while (j >= 0 && sorted[j] > x) {
                sorted[j + 1] = sorted[j]
                j--
            }
            sorted[j + 1] = x
        }
        return sorted[n / 2]
    }

    /** 0 for a song that is the same in both ears: there the whole song is in the middle, and would go. */
    private fun stereo(s: Double, d: Double): Double {
        allShared = allShared * memory + s
        allApart = allApart * memory + d
        if (allShared < 1e-6) return 1.0
        val part = ((allApart / allShared - 0.0001) / 0.0009).coerceIn(0.0, 1.0)
        // With a map, songs without stereo work too.
        val lost = part < 0.5 && known < 0.5
        if (++frames > sure && mono != lost) {
            mono = lost
            onMono(lost)
        }
        return part
    }

    fun clear() {
        for (a in input + output) a.fill(0.0)
        for (p in past) p.fill(0f)
        shared.fill(0.0)
        apart.fill(0.0)
        ready = 0
        filled = 0
        mix = 0.0
        frames = 0
        known = 0.0
        first = true
        allShared = 0.0
        allApart = 0.0
        if (mono == true) onMono(false)
        mono = null
    }

    private companion object {
        const val SIZE = 2048
        const val STEP = SIZE / 4
        const val BINS = SIZE / 2 + 1
        const val PAST = 9
        const val NEAR = 17
        /** How fast the map takes over from the guess: about a seventh of a second. */
        const val BLEND = 0.08
        /** Above this pitch of the map its last ones count together. */
        const val TOP = 450
    }
}
