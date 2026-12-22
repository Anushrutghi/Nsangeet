package app.wubz.player

private val NUMBER = Regex("""^\s*\d+[.)]\s+""")
private val DASHED = Regex("""^(.+?)\s+[-–—]\s+(.+)$""")
private val TITLE_COLUMN = Regex("""^(track name|title|song|track|name|song name)$""")

private fun csvRows(text: String): List<List<String>> {
    val rows = mutableListOf(mutableListOf(StringBuilder()))
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        val row = rows.last()
        when {
            quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { row.last().append('"'); i++ }
            c == '"' -> quoted = !quoted
            quoted -> row.last().append(c)
            c == ',' -> row.add(StringBuilder())
            c == '\n' -> rows.add(mutableListOf(StringBuilder()))
            c != '\r' -> row.last().append(c)
        }
        i++
    }
    return rows.map { r -> r.map { it.toString() } }
}

/** Reads "Artist - Title" lines, or a CSV with track and artist columns. The website does the same. */
fun parseList(text: String): List<SpotifyTrack> {
    val clean = text.removePrefix("\uFEFF").trim()
    if (clean.isEmpty()) return emptyList()
    val head = clean.lineSequence().first().lowercase()
    if ("," in head && "artist" in head) {
        val rows = csvRows(clean)
        val columns = rows[0].map { it.trim().lowercase() }
        val t = columns.indexOfFirst { TITLE_COLUMN.matches(it) }
        val a = columns.indexOfFirst { it.startsWith("artist") }
        if (t >= 0 && a >= 0) {
            return rows.drop(1).map { SpotifyTrack(it.getOrElse(t) { "" }.trim(), it.getOrElse(a) { "" }.trim(), 0) }.filter { it.title.isNotEmpty() }
        }
    }
    return clean.lines().map { it.replace(NUMBER, "").trim() }.filter { it.isNotEmpty() }.map { line ->
        DASHED.find(line)?.destructured?.let { (artist, title) -> SpotifyTrack(title, artist, 0) } ?: SpotifyTrack(line, "", 0)
    }
}

private val YOUTUBE_LINK = Regex("""(?:youtu\.be/|(?:www\.|m\.|music\.)?youtube\.com/(?:watch\?(?:[^#\s]*&)?v=|shorts/|live/|embed/))([\w-]{11})(?![\w-])""")

/** The video in a YouTube link, or null. */
fun youtubeId(text: String): String? = YOUTUBE_LINK.find(text)?.groupValues?.get(1)
