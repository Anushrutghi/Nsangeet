package app.wubz.player

import java.text.Normalizer

internal val VERSION = Regex("""\b(remix|live|cover|slowed|reverb|sped|nightcore|acoustic|unplugged|instrumental|kar[ao]+ke|sequel|lofi|lo-fi|mashup|reprise|version)\b""")
private val BRACKETS = Regex("""[(\[][^)\]]*[)\]]""")
private val MARKS = Regex("""\p{Mn}+""")
private val NOT_WORDS = Regex("""[^\p{L}\p{M}\p{N}]+""")

internal fun plain(s: String): String {
    val latin = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
    // Accents don't matter in Latin text; in Devanagari the marks are vowels.
    return (if (latin.any { it in 'ऀ'..'ॿ' }) latin else latin.replace(MARKS, "")).replace(NOT_WORDS, "")
}

/** The same for two uploads of one song, but not for its remix or live version. */
fun songKey(song: Song): String {
    val title = song.title.lowercase().replace(BRACKETS) { if (VERSION.containsMatchIn(it.value)) it.value else "" }
    return "${plain(title).ifEmpty { plain(song.title) }}|${plain(song.mainArtist)}"
}

/**
 * One list of results for a search: catalog songs first, then YouTube's songs,
 * then other uploads, each song once. Every [more] adds a page.
 */
class SearchFeed(private val query: String, catalog: Catalog, private val source: SearchSource) {
    private val found = LinkedHashMap<String, Song>()
    private val next = mutableMapOf<Kind, Any?>()
    private val finished = mutableSetOf<Kind>()
    private var turns = 0

    init {
        catalog.search(query).take(12).forEach { found.putIfAbsent(songKey(it), it) }
    }

    val songs get() = found.values.toList()
    val done get() = finished.size == Kind.entries.size

    /** Loads the next page. Blocks: call it off the main thread. */
    fun more() {
        val before = found.size
        // A page can hold nothing new, so keep going until the list grows.
        repeat(4) {
            if (done || found.size > before) return
            // Two pages of songs first, then uploads and songs in turn.
            val turn = turns++
            val wanted = if (turn < 2 || turn % 2 == 1) Kind.Songs else Kind.Videos
            val kind = if (wanted in finished) Kind.entries.first { it !in finished } else wanted
            val page = source.page(query, kind, next[kind])
            next[kind] = page.next
            if (page.next == null || page.songs.isEmpty()) finished += kind
            for (song in page.songs) {
                // Uploads include vlogs and hour-long jukeboxes: keep what is as long as a song.
                if (kind == Kind.Videos && song.duration !in 60..900) continue
                if (found.values.any { it.id == song.id }) continue
                val key = songKey(song)
                val have = found[key]
                if (have == null) found[key] = song
                // The catalog knows a song's lyrics; YouTube Music has its real cover.
                else if (have.art == null && song.art != null) found[key] = have.copy(art = song.art)
            }
        }
    }
}
