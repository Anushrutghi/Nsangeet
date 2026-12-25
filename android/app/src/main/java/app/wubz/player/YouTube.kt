package app.wubz.player

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream

/** One page of search results and how to get the next; [next] is null on the last page. */
class Results(val songs: List<Song>, val next: Any?)

enum class Kind(val filter: String) {
    /** YouTube Music's songs: official audio with square covers. */
    Songs("music_songs"),

    /** Every other upload. */
    Videos("videos"),
}

fun interface SearchSource {
    fun page(query: String, kind: Kind, next: Any?): Results
}

/** YouTube asked for a break. Asking on would only make it longer. */
class YouTubeBusy : IOException("YouTube is limiting searches")

/** Everything WUBZ asks YouTube for. All of it blocks: call it off the main thread. */
object YouTube : SearchSource {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    init {
        NewPipe.init(HttpDownloader(client))
    }

    /** A direct audio link for a video. */
    fun audioUrl(videoId: String, quality: Quality): String {
        val info = info(videoId, "sound")
        val streams = info.audioStreams.filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        val best = streams.maxByOrNull { it.averageBitrate }
        val pick = when (quality) {
            Quality.Low -> streams.minByOrNull { it.averageBitrate }
            Quality.Normal -> streams.filter { it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate } ?: best
            Quality.Best -> best
        } ?: throw IOException("No audio in $videoId")
        return pick.content
    }

    private class Answer(val info: StreamInfo, val at: Long = System.currentTimeMillis(), val used: MutableSet<String> = mutableSetOf())
    private val answers = object : LinkedHashMap<String, Answer>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, Answer>) = size > 12
    }

    /**
     * What YouTube says about a video. One answer serves its sound, its picture and the look for a clip, because YouTube blocks who asks
     * too often. But whoever asks again for the same [use] got a link that failed, and needs a new answer.
     */
    private fun info(id: String, use: String): StreamInfo {
        synchronized(answers) {
            answers[id]?.let { if (System.currentTimeMillis() - it.at < 600_000 && it.used.add(use)) return it.info }
        }
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        synchronized(answers) { answers[id] = Answer(info).also { it.used += use } }
        return info
    }

    /** Every phone can show these. */
    private fun pictures(info: StreamInfo) = (info.videoOnlyStreams + info.videoStreams)
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.MPEG_4 }
        .let { all -> all.filter { it.codec.orEmpty().startsWith("avc") }.ifEmpty { all } }

    /** A link to the picture of a video, without sound: the song itself keeps playing beside it. */
    fun videoUrl(videoId: String, quality: Quality): String {
        val most = when (quality) { Quality.Low -> 480; Quality.Normal -> 720; Quality.Best -> 1080 }
        val streams = pictures(info(videoId, "picture"))
        // Tall videos count by their width.
        fun lines(s: VideoStream) = if (s.width > 0) minOf(s.width, s.height) else s.height
        val pick = streams.filter { lines(it) in 1..most }.maxByOrNull(::lines) ?: streams.minByOrNull(::lines) ?: throw IOException("No video in $videoId")
        return pick.content
    }

    /** True for a video that is only a cover: made by YouTube from an album, or with next to nothing in its file. */
    fun isStill(videoId: String): Boolean {
        val info = info(videoId, "still")
        if (info.uploaderName.orEmpty().endsWith(TOPIC)) return true
        val size = pictures(info).filter { it.height in 1..480 }.maxByOrNull { it.height }?.itagItem?.contentLength ?: return false
        return size > 0 && info.duration > 0 && size * 8 / info.duration < 45_000
    }

    /** The music videos of songs. */
    val clips = Clips(::uploads, ::isStill)

    private fun uploads(query: String): List<Upload> {
        val search = ServiceList.YouTube.getSearchExtractor(query, listOf(Kind.Videos.filter), "")
        search.fetchPage()
        return search.initialPage.items.filterIsInstance<StreamInfoItem>().mapNotNull {
            val id = runCatching { ServiceList.YouTube.streamLHFactory.getId(it.url) }.getOrNull() ?: return@mapNotNull null
            Upload(id, it.name, it.uploaderName.orEmpty(), it.duration.toInt().coerceAtLeast(0), it.viewCount, it.isUploaderVerified)
        }
    }

    /** The song in a pasted YouTube link. */
    fun video(id: String): Song {
        val info = info(id, "song")
        val (title, artist) = tidyTitle(info.name, info.uploaderName.orEmpty())
        return Song("yt-$id", title, artist, "", listOf(id), info.duration.toInt().coerceAtLeast(0))
    }

    /** First pages of the last searches, so going back to one is instant and asks nothing. */
    private val before = object : LinkedHashMap<Pair<String, Kind>, Pair<Long, Results>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<String, Kind>, Pair<Long, Results>>) = size > 200
    }

    override fun page(query: String, kind: Kind, next: Any?): Results {
        if (next != null) return ask(query, kind, next)
        val key = query.trim().lowercase() to kind
        synchronized(before) { before[key] }?.let { (at, results) -> if (System.currentTimeMillis() - at < 3_600_000) return results }
        return ask(query, kind, null).also { if (it.songs.isNotEmpty()) synchronized(before) { before[key] = System.currentTimeMillis() to it } }
    }

    private fun ask(query: String, kind: Kind, next: Any?): Results {
        val search = ServiceList.YouTube.getSearchExtractor(query, listOf(kind.filter), "")
        val page = if (next == null) {
            search.fetchPage()
            search.initialPage
        } else {
            search.getPage(next as Page)
        }
        return Results(songs(page.items), page.nextPage)
    }

    /** Songs that go well with this one. */
    fun similar(song: Song): List<Song> {
        val id = song.videoIds[0]
        val mix = ServiceList.YouTube.getPlaylistExtractor("https://www.youtube.com/watch?v=$id&list=RD$id")
        mix.fetchPage()
        return songs(mix.initialPage.items).filter { it.videoIds[0] != id }
    }

    fun playlist(id: String): List<Song> {
        val list = ServiceList.YouTube.getPlaylistExtractor("https://www.youtube.com/playlist?list=$id")
        list.fetchPage()
        return songs(list.initialPage.items)
    }

    /** YouTube's own weekly top 100 lists. */
    val CHARTS = listOf(
        "Top songs in India" to "PL4fGSI1pDJn4pTWyM3t61lOyZ6_4jcNOw",
        "Top songs in the world" to "PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i",
    )

    private fun songs(items: List<InfoItem>) = items.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
        val id = runCatching { ServiceList.YouTube.streamLHFactory.getId(item.url) }.getOrNull() ?: return@mapNotNull null
        val cover = item.thumbnails.lastOrNull()?.url
        val (title, artist) = tidyTitle(item.name, item.uploaderName.orEmpty())
        Song(
            id = "yt-$id",
            title = title,
            artist = artist,
            lang = "",
            videoIds = listOf(id),
            duration = item.duration.toInt().coerceAtLeast(0),
            // Album covers are square, and their address says which size to send.
            art = cover?.takeIf { SIZE.containsMatchIn(it) }?.replace(SIZE, "=w544-h544"),
        )
    }.distinctBy { it.id }

    private val SIZE = Regex("""=w\d+-h\d+""")
}

private val CLUTTER = Regex(
    """\s*[(\[][^)\]]*\b(official|lyrics?|audio|video|visuali[sz]er|4k|hd|mv)\b[^)\]]*[)\]]|\s+[-|]?\s*official (music )?(video|audio)\s*$""",
    RegexOption.IGNORE_CASE,
)

/** "The Weeknd - Starboy (Official Video)" by The Weeknd becomes "Starboy". */
fun tidyTitle(title: String, artist: String): Pair<String, String> {
    val channel = artist.removeSuffix(" - Topic").trim()
    val clean = title.replace(CLUTTER, "").split(" | ", " || ")[0].trim(' ', '|', '-').ifEmpty { title }
    val parts = clean.split(" - ", limit = 2)
    return if (parts.size == 2 && channel.isNotEmpty() && parts[0].contains(channel, ignoreCase = true)) {
        parts[1].trim() to parts[0].trim()
    } else {
        clean to channel
    }
}

private class HttpDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .header("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { r ->
            if (r.code == 429 || r.code == 403 && "/search" in r.request.url.encodedPath) throw YouTubeBusy()
            return Response(r.code, r.message, r.headers.toMultimap(), r.body!!.string(), r.request.url.toString())
        }
    }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}
