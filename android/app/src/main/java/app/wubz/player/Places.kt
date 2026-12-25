package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * 8D: carries the song around your head. A sound at one side reaches the far ear later, softer and duller,
 * and from behind both ears hear it duller. Those are the signs the brain uses to place a sound. Bass stays in the
 * middle: nobody can tell where it comes from, and moving it only makes it weak.
 */
internal class Around(private val rate: Int) {
    /** The way from one of the song's two sides to one ear. */
    private inner class Path {
        var wait = -1.0
        var loud = 0.0
        var bright = 0.0
        var x1 = 0.0
        var y1 = 0.0
    }

    private val lines = Array(2) { Late(rate / 500) }
    private val paths = Array(4) { Path() }
    private val low = DoubleArray(2)
    private val floor = Biquad(rate).highpass(200.0)
    private val high = Array(2) { DoubleArray(BLOCK) }
    private val goalWait = DoubleArray(2)
    private val goalLoud = DoubleArray(2)
    private val goalBright = DoubleArray(2)
    private var angle = 0.0
    private val out = Array(2) { DoubleArray(BLOCK) }
    private val dullKeep = 1 - exp(-2 * PI * 2600 / rate)
    private var behind = 0.0

    // The head as a ball: the known answer for how it shades sound.
    private val reach = 0.0875 / 343 * rate // sounds that pass while it crosses half a head
    private val tau = reach / 2

    fun run(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double, seconds: Double) {
        angle += 2 * PI * n / (rate * seconds)
        if (angle > 2 * PI) angle -= 2 * PI
        out[0].fill(0.0, 0, n)
        out[1].fill(0.0, 0, n)
        l.copyInto(high[0], 0, 0, n)
        r.copyInto(high[1], 0, 0, n)
        floor.run(high[0], n, 0)
        floor.run(high[1], n, 1)
        val oldBehind = behind
        behind = (1 - cos(angle)) / 2
        for (s in 0..1) {
            // The two sides of the song stay apart while they circle, so it keeps its stereo.
            val at = angle + if (s == 0) -SPREAD else SPREAD
            val x = high[s]
            val line = lines[s]
            val p0 = paths[s * 2]
            val p1 = paths[s * 2 + 1]
            for (e in 0..1) {
                val near = if (e == 0) -sin(at) else sin(at) // how much this ear faces it: -1 to 1
                goalWait[e] = reach * (if (near >= 0) 1 - near else 1 + asin(-near)) + 2
                goalLoud[e] = 10.0.pow((near * 5.6 - 1.6) / 20)
                goalBright[e] = 1.05 + 0.95 * cos(acos(near) * 180 / 150)
                val p = if (e == 0) p0 else p1
                if (p.wait < 0) {
                    p.wait = goalWait[e]
                    p.loud = goalLoud[e]
                    p.bright = goalBright[e]
                }
            }
            for (k in 0 until n) {
                line.put(x[k])
                for (e in 0..1) {
                    val p = if (e == 0) p0 else p1
                    val part = (k + 1.0) / n
                    val v = line.get(p.wait + (goalWait[e] - p.wait) * part) * (p.loud + (goalLoud[e] - p.loud) * part)
                    val bright = p.bright + (goalBright[e] - p.bright) * part
                    // One pole and one zero: lows pass, highs become [bright] times as strong.
                    val y = ((1 + 2 * tau * bright) * v + (1 - 2 * tau * bright) * p.x1 - (1 - 2 * tau) * p.y1) / (1 + 2 * tau)
                    p.x1 = v
                    p.y1 = y
                    out[e][k] += y
                }
            }
            for (e in 0..1) {
                val p = if (e == 0) p0 else p1
                p.wait = goalWait[e]
                p.loud = goalLoud[e]
                p.bright = goalBright[e]
            }
        }
        var amount = from
        for (k in 0 until n) {
            amount += step
            val back = (oldBehind + (behind - oldBehind) * k / n) * 0.60
            for (e in 0..1) {
                val o = out[e]
                low[e] += (o[k] - low[e]) * dullKeep
                val placed = low[e] + (o[k] - low[e]) * (1 - back)
                val x = if (e == 0) l else r
                x[k] += (placed * LEVEL - high[e][k]) * amount
            }
        }
    }

    fun clear() {
        for (line in lines) line.clear()
        for (p in paths) { p.wait = -1.0; p.x1 = 0.0; p.y1 = 0.0 }
        low.fill(0.0)
        floor.clear()
        angle = 0.0
        behind = 0.0
    }

    private companion object {
        const val SPREAD = 0.5
        const val LEVEL = 0.83
    }
}

/**
 * A concert hall: eight long echoes that feed each other and slowly drift, so no single echo or ringing
 * tone can be heard. Before them come a few single echoes from the nearest walls, which tell the ear how big the
 * hall is. Bass stays out of it, and the hall steps back while the song is loud, so voices stay clear.
 */
internal class Room(private val rate: Int) {
    private class Diffuser(size: Int) {
        private val line = DoubleArray(size)
        private var at = 0
        fun next(x: Double): Double {
            val held = line[at]
            val y = held - 0.62 * x
            line[at] = x + 0.62 * y
            if (++at == line.size) at = 0
            return y
        }
        fun clear() = line.fill(0.0)
    }

    private fun ms(v: Double) = (v * rate / 1000).toInt()
    private val sizes = doubleArrayOf(37.1, 41.9, 47.3, 53.9, 59.3, 67.1, 73.7, 83.3)
    private val lengths = DoubleArray(8) { sizes[it] * rate / 1000 }
    private val lines = Array(8) { Late(lengths[it].toInt() + 40) }
    private val keep = DoubleArray(8)
    private val soft = DoubleArray(8)
    private val tap = DoubleArray(8)
    private val diffusers = Array(2) { ch -> listOf(4.3, 7.1, 11.7, 17.3).map { Diffuser(ms(it + ch * 0.9)) } }
    private val before = Array(2) { Late(ms(60.0) + 8) }
    private val floors = Biquad(rate).highpass(190.0)
    private val send = Array(2) { DoubleArray(BLOCK) }
    private val damp = 1 - exp(-2 * PI * 6000 / rate)
    private var drift = 0.0
    private var size = -1.0
    private val fill = 1 - exp(-1.0 / (rate * 0.012))
    /** It fills up softly: a sudden start would come back as a click. */
    private var feed = 0.0

    /** The nearest walls: when each echo comes to the left and to the right ear, and how loud. */
    private val walls = arrayOf(doubleArrayOf(11.3, 19.7, 31.1, 46.9), doubleArrayOf(13.9, 23.3, 28.7, 51.7)).map { w -> DoubleArray(4) { w[it] * rate / 1000 } }
    private val wallLoud = doubleArrayOf(0.42, -0.34, 0.27, -0.2)
    private val near = DoubleArray(2)
    private val wallDull = 1 - exp(-2 * PI * 8000 / rate)
    private val follow = 1 - exp(-1.0 / (rate * 0.06))
    private var songLoud = 0.0
    private var hallLoud = 0.0

    fun run(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double) {
        val now = from + step * n
        if (now != size) {
            size = now
            val seconds = 1.2 + 2.2 * now
            for (i in 0 until 8) keep[i] = 10.0.pow(-3 * lengths[i] / (seconds * rate))
        }
        l.copyInto(send[0], 0, 0, n)
        r.copyInto(send[1], 0, 0, n)
        floors.run(send[0], n, 0)
        floors.run(send[1], n, 1)
        var wave = sin(drift) * 7
        var other = cos(drift) * 7
        drift += 2 * PI * 0.45 * n / rate
        val waveStep = (sin(drift) * 7 - wave) / n
        val otherStep = (cos(drift) * 7 - other) / n
        if (drift > 2 * PI) drift -= 2 * PI
        val wait = 18.0 * rate / 1000
        var amount = from
        for (k in 0 until n) {
            amount += step
            feed += (1 - feed) * fill
            before[0].put(send[0][k] * feed * feed)
            before[1].put(send[1][k] * feed * feed)
            var inL = before[0].near(wait)
            var inR = before[1].near(wait)
            for (d in diffusers[0]) inL = d.next(inL)
            for (d in diffusers[1]) inR = d.next(inR)
            var sum = 0.0
            wave += waveStep
            other += otherStep
            for (i in 0 until 8) {
                val move = when (i and 3) { 0 -> wave; 1 -> other; 2 -> -wave; else -> -other }
                val y = lines[i].near(lengths[i] + move)
                soft[i] += (y - soft[i]) * damp
                val t = soft[i] * keep[i]
                tap[i] = t
                sum += t
            }
            sum /= 4
            for (i in 0 until 8) lines[i].put(tap[i] - sum + if (i and 1 == 0) inL else inR)
            val wetL = tap[0] - tap[1] + tap[2] + tap[3] + tap[4] - tap[5] - tap[6] + tap[7]
            val wetR = tap[0] + tap[1] - tap[2] + tap[3] - tap[4] - tap[5] + tap[6] + tap[7]
            var wallL = 0.0
            var wallR = 0.0
            for (i in 0 until 4) {
                // Each ear also gets some from the other side.
                wallL += before[i and 1].near(walls[0][i]) * wallLoud[i]
                wallR += before[1 - (i and 1)].near(walls[1][i]) * wallLoud[i]
            }
            near[0] += (wallL - near[0]) * wallDull
            near[1] += (wallR - near[1]) * wallDull
            songLoud += (abs(l[k]) + abs(r[k]) - songLoud) * follow
            hallLoud += (abs(wetL) + abs(wetR) - hallLoud) * follow
            val back = 1 - 0.45 * songLoud / (songLoud + hallLoud + 1e-9)
            // The song makes room for the hall, but keeps its bass.
            l[k] += (-send[0][k] * 0.14 + wetL * back * WET + near[0]) * amount
            r[k] += (-send[1][k] * 0.14 + wetR * back * WET + near[1]) * amount
        }
        for (i in 0 until 8) if (abs(soft[i]) < 1e-15) soft[i] = 0.0
    }

    fun clear() {
        for (x in lines) x.clear()
        for (x in before) x.clear()
        for (side in diffusers) for (d in side) d.clear()
        soft.fill(0.0)
        floors.clear()
        near.fill(0.0)
        songLoud = 0.0
        hallLoud = 0.0
        feed = 0.0
    }

    private companion object {
        const val WET = 0.50
    }
}
