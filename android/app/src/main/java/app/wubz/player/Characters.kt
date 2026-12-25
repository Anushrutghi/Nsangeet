package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/** Random sounds without making garbage: noise for the old machines. */
private class Noise(private var seed: Int) {
    /** -1 to 1. */
    fun next(): Double {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return seed / 2147483648.0
    }
}

/** Follows how loud the song is, so that hiss and crackle stop when the song does. */
private class Loud(rate: Int) {
    private val fall = exp(-1.0 / (rate * 0.4))
    private val rise = 1 - exp(-1.0 / (rate * 0.02))
    var now = 0.0
        private set

    fun hear(x: Double): Double {
        val a = abs(x)
        now = if (a > now) now + (a - now) * rise else now * fall
        return (now * 12).coerceAtMost(1.0)
    }

    fun clear() { now = 0.0 }
}

/**
 * Fades an effect in only after its filters have settled, and out before they open again: a filter that
 * moves fast clicks.
 */
private class Edge(private val rate: Int) {
    private val song = Array(2) { DoubleArray(BLOCK) }
    private var since = 0
    private var depth = 0.0

    /** Keeps the song as it is, and tells how strong the effect should be now. */
    fun before(l: DoubleArray, r: DoubleArray, n: Int, goal: Double): Double {
        l.copyInto(song[0], 0, 0, n)
        r.copyInto(song[1], 0, 0, n)
        depth = if (since == 0) goal else depth + (goal - depth) * minOf(1.0, n / (rate * if (goal > depth) 0.010 else 0.25))
        return depth
    }

    fun after(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double) {
        val filled = rate * 45 / 1000
        for (k in 0 until n) {
            if (since < rate) since++
            val part = minOf(1.0, (from + step * (k + 1)) * 5, (since - filled) / (rate * 0.03)).coerceAtLeast(0.0)
            if (part >= 1) continue
            l[k] = song[0][k] + (l[k] - song[0][k]) * part
            r[k] = song[1][k] + (r[k] - song[1][k]) * part
        }
    }

    fun clear() {
        since = 0
        depth = 0.0
    }
}

/** Lo-fi: a worn cassette. The pitch wavers, highs are gone, loud parts are squeezed, and there is soft hiss and crackle. */
internal class Tape(private val rate: Int) {
    private val lines = Array(2) { Late(rate / 60) }
    private val top = Biquad(rate)
    private val warm = Biquad(rate)
    private val mud = Biquad(rate)
    private val noise = Noise(9173)
    private val loud = Loud(rate)
    private var slow = 0.0
    private var fast = 0.0
    private var hiss = 0.0
    private var tick = 0.0
    private var tickSide = 0.0
    private var set = -1.0
    private val edge = Edge(rate)
    private var depth = 0.0

    fun run(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double) {
        val before = depth
        val goal = edge.before(l, r, n, from + step * n)
        depth = goal
        if (goal != set) {
            set = goal
            top.lowpass(17000 * (7200.0 / 17000).pow(goal), 0.65)
            warm.peak(130.0, 0.8, 2.5 * goal)
            mud.peak(380.0, 0.9, -2.0 * goal)
        }
        val drive = 1 + 1.1 * goal
        // Up to 8 cents of slow drift, and a fine flutter.
        fun wait(amount: Double) = amount * rate / 1000 * (3.0 + 1.35 * sin(slow) + 0.3 * sin(slow * 2.7) + 0.025 * sin(fast)) + 1
        var wait = wait(before)
        slow += 2 * PI * 0.55 * n / rate
        fast += 2 * PI * 6.3 * n / rate
        val waitStep = (wait(goal) - wait) / n
        var amount = before
        val change = (goal - before) / n
        for (k in 0 until n) {
            amount += change
            wait += waitStep
            lines[0].put(l[k])
            lines[1].put(r[k])
            val a = lines[0].get(wait)
            val b = lines[1].get(wait)
            val here = loud.hear((a + b) / 2) * amount
            hiss += (noise.next() - hiss) * 0.4
            // About three small ticks a second, some louder than others.
            val chance = abs(noise.next())
            if (chance < 3.0 / rate) {
                val v = noise.next()
                tick = v * abs(v) * 0.07
                tickSide = noise.next()
            }
            tick *= 0.80
            val lift = 1 + 0.25 * amount
            l[k] = tanh(a * drive) / drive * lift + here * (hiss * 0.0028 + tick * (1 + tickSide * 0.6))
            r[k] = tanh(b * drive) / drive * lift + here * (hiss * 0.0028 + tick * (1 - tickSide * 0.6))
        }
        if (slow > 2 * PI * 1000) slow -= 2 * PI * 1000
        if (fast > 2 * PI) fast -= 2 * PI
        for (ch in 0..1) {
            top.run(if (ch == 0) l else r, n, ch)
            warm.run(if (ch == 0) l else r, n, ch)
            mud.run(if (ch == 0) l else r, n, ch)
        }
        edge.after(l, r, n, from, step)
    }

    fun clear() {
        for (x in lines) x.clear()
        top.clear(); warm.clear(); mud.clear(); loud.clear()
        tick = 0.0
        depth = 0.0
        edge.clear()
    }
}

/** A small old radio: one tinny speaker, driven too hard, with a little static. */
internal class OldRadio(private val rate: Int) {
    private val floors = List(2) { Biquad(rate).highpass(330.0) }
    private val tops = List(2) { Biquad(rate).lowpass(3900.0) }
    private val nose = Biquad(rate).peak(1500.0, 1.1, 5.0)
    private val noise = Noise(4421)
    private val loud = Loud(rate)
    private var static = 0.0
    private var sway = 0.0
    private val one = DoubleArray(BLOCK)

    fun run(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double) {
        for (k in 0 until n) one[k] = (l[k] + r[k]) / 2
        for (f in floors) f.run(one, n, 0)
        nose.run(one, n, 0)
        sway += 2 * PI * 0.31 * n / rate
        val hum = 0.012 * (1 + 0.6 * sin(sway) * sin(sway * 3.7))
        for (k in 0 until n) {
            val here = loud.hear((l[k] + r[k]) / 2)
            static += (noise.next() - static) * 0.6
            // Bent more on one side than on the other, as a tired tube does.
            val x = one[k] * 2.7
            one[k] = (tanh(x + 0.18) - 0.1781) * 0.72 + static * here * hum
        }
        if (sway > 2 * PI * 1000) sway -= 2 * PI * 1000
        for (f in tops) f.run(one, n, 0)
        var amount = from
        for (k in 0 until n) {
            amount += step
            l[k] += (one[k] - l[k]) * amount
            r[k] += (one[k] - r[k]) * amount
        }
    }

    fun clear() {
        for (f in floors + tops) f.clear()
        nose.clear(); loud.clear()
    }
}

/** Under water: only lows get through, and the surface moves above you. */
internal class Water(private val rate: Int) {
    private val lines = Array(2) { Late(rate / 40) }
    private val tops = List(2) { Biquad(rate) }
    private var wave = 0.0
    private val edge = Edge(rate)
    private var depth = 0.0

    fun run(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double) {
        val before = depth
        val goal = edge.before(l, r, n, from + step * n)
        depth = goal
        val open = sin(wave) * 0.75 + sin(wave * 2.3) * 0.25 // -1 to 1
        val hz = 16000 * (680.0 / 16000).pow(goal) * 2.0.pow(0.8 * open * goal)
        tops[0].lowpass(hz, 0.6)
        tops[1].lowpass(hz, 0.95)
        // The sides waver against each other, so the sound floats.
        fun left() = rate / 1000 * (7 + 3.2 * sin(wave * 1.9)) + 1
        fun right() = rate / 1000 * (7 + 3.2 * sin(wave * 1.9 + 1.7)) + 1
        fun lean(amount: Double) = 0.22 * amount * sin(wave * 0.8)
        var left = left()
        var right = right()
        var lean = lean(before)
        wave += 2 * PI * 0.17 * n / rate
        val leftStep = (left() - left) / n
        val rightStep = (right() - right) / n
        val leanStep = (lean(goal) - lean) / n
        var amount = before
        val change = (goal - before) / n
        for (k in 0 until n) {
            amount += change
            left += leftStep
            right += rightStep
            lean += leanStep
            lines[0].put(l[k])
            lines[1].put(r[k])
            val a = lines[0].get(left)
            val b = lines[1].get(right)
            val lift = 1 + 0.55 * amount
            l[k] = a * (1 - lean) * lift
            r[k] = b * (1 + lean) * lift
        }
        if (wave > 2 * PI * 1000) wave -= 2 * PI * 1000
        for (f in tops) {
            f.run(l, n, 0)
            f.run(r, n, 1)
        }
        edge.after(l, r, n, from, step)
    }

    fun clear() {
        for (x in lines) x.clear()
        for (f in tops) f.clear()
        depth = 0.0
        edge.clear()
    }
}
