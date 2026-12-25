package app.wubz.player

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.log10

/** An upload as YouTube's search shows it, with its whole title. */
data class Upload(val id: String, val title: String, val channel: String, val seconds: Int, val views: Long = 0, val verified: Boolean = false)

/**
 * Finds the music video of a song. About half of all songs come from uploads that only show the album cover;
 * their videos are other uploads, with their own sound.
 */
class Clips(
    private val search: (String) -> List<Upload>,
    /** True when an upload only shows one picture. */
    private val isStill: (String) -> Boolean,
) {
    private val known = ConcurrentHashMap<String, Upload>()

    /** The music video of a song whose own upload is only a picture. Null when its own moves, or when there is no video. Blocks. */
    fun find(song: Song): Upload? {
        known[song.id]?.let { return it.takeIf { it !== NONE } }
        val clip = if (!isStill(song.videoIds[0])) null else choose(song, search("${song.title} ${song.mainArtist} official video")).take(TRIES).firstOrNull { up ->
            try {
                !isStill(up.id)
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                false // private, or not for this country
            }
        }
        known[song.id] = clip ?: NONE
        return clip
    }

    companion object {
        private const val TRIES = 3
        private val NONE = Upload("", "", "", 0)
        private val EXTRA = Regex("""\s*[(\[][^)\]]*[)\]]|\s+-\s+.*""")
        private val OFFICIAL = Regex("""\b(official|music)\s+(music\s+|hd\s+|4k\s+)?video\b|\bm/?v\b|\bfull (video )?song\b|\bvideo song\b""")
        /** The right sound, but less to see. */
        private val DULL = Regex("""\b(lyrics?|lyrical|audio|visuali[sz]er)\b""")
        /** Not the song as it was released. */
        private val NEVER = Regex("""\b(jukebox|status|reaction|dance|choreography|teaser|trailer|promo|making|behind|tutorial|lesson|chords|bass boosted|8d|loop|hour|shorts?|roblox|parody|funny|session|series|concert|performance|fest|festival|tribute|edit|2\.0)\b""")

        /** Uploads that are surely this song, the likeliest music video first. */
        fun choose(song: Song, uploads: List<Upload>): List<Upload> {
            val title = plain(song.title.replace(EXTRA, "")).ifEmpty { plain(song.title) }
            val artists = song.artist.split(Regex("""\s*(?:&|,|\bft\.?|\bfeat\.?)\s*""", RegexOption.IGNORE_CASE)).map { plain(it.removePrefix("The ")) }.filter { it.isNotEmpty() }
            fun versions(text: String) = VERSION.findAll(text.lowercase()).map { it.value }.toSet()
            val version = versions(song.title)
            val usual = NEVER.findAll(song.title.lowercase()).map { it.value }.toSet()
            return uploads.mapNotNull { up ->
                val name = up.title.lowercase()
                val channel = plain(up.channel)
                if (up.id in song.videoIds && up.channel.endsWith(TOPIC) || title !in plain(up.title) || versions(name) != version) return@mapNotNull null
                if (NEVER.findAll(name).any { it.value !in usual }) return@mapNotNull null
                val longer = if (song.duration > 0 && up.seconds > 0) up.seconds - song.duration else 0
                val theirs = artists.any { it in channel || channel.length > 3 && channel in it }
                if (!theirs && !up.verified && artists.none { it in plain(up.title) }) return@mapNotNull null
                // Official videos often have a story around the song. Any other upload must be as long as the song itself.
                val official = OFFICIAL.containsMatchIn(name)
                val most = if (!theirs && !up.verified) 10 else if (official) 150 else 45
                // Films show a shorter cut of some songs.
                if (longer !in (if (most == 10) -10 else -70)..most) return@mapNotNull null
                var score = log10(up.views + 1.0) / 2 - abs(longer) / 30.0
                if (theirs) score += 3
                if (up.verified) score += 2
                if (official) score += 3
                if (DULL.containsMatchIn(name)) score -= 4
                up to score
            }.sortedByDescending { it.second }.map { it.first }
        }
    }
}

/** What YouTube adds to the name of a channel that it makes itself, from albums: their videos are only the cover. */
const val TOPIC = " - Topic"
