package app.wubz.player

import kotlin.math.abs

/** The part of a song that Remix plays, in seconds. */
data class Hook(val start: Double, val end: Double)

/** Where to start without lyrics: about a third of the way in. */
fun guessHook(song: Song, length: Int): Hook {
    val total = if (song.duration > 0) song.duration.toDouble() else 210.0
    val start = (total * 0.35).coerceIn(4.0, maxOf(4.0, total - 25))
    return Hook(start, minOf(start + length, maxOf(start + 12, total - 3)))
}

/**
 * Starts at the line that is sung most often, the chorus, and ends at the start
 * of the line nearest [length] seconds later, so a song never leaves mid-word.
 */
fun findHook(song: Song, lyrics: Lyrics?, length: Int): Hook {
    val guess = guessHook(song, length)
    val lines = lyrics?.lines.orEmpty()
    if (lyrics == null || lines.size < 6) return guess
    val total = if (song.duration > 0) song.duration.toDouble() else lines.last().time + 15
    val shift = lyrics.shift(song, total)
    val chorus = lines.groupBy { l -> l.text.lowercase().filter { it.isLetterOrDigit() } }
        .filter { (words, times) -> words.length >= 8 && times.size >= 2 }
        .maxByOrNull { it.value.size }?.value?.first()
    fun nearest(t: Double) = lines.minBy { abs(it.time + shift - t) }.time + shift
    val start = (chorus?.let { it.time + shift } ?: nearest(guess.start)).coerceIn(4.0, maxOf(4.0, total - 25))
    val line = nearest(start + length)
    val end = if (abs(line - start - length) <= 7) line else start + length
    return Hook(start, end.coerceIn(start + 12, maxOf(start + 12, total - 3)))
}
