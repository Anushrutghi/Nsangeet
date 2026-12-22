package app.wubz.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private val data = File(System.getProperty("wubz.data") ?: "../../app/data")
    private val catalog = Catalog(File(data, "catalog.json").readText(), File(data, "playlists.json").readText())

    @Test
    fun loadsEverySong() {
        assertTrue(catalog.songs.size > 400)
        assertEquals(100, catalog.hits.songs.size)
        assertEquals(catalog.songs.maxOf { it.views }, catalog.hits.songs[0].views)
        assertEquals("6.4B plays", plays(6_400_000_000))
        assertEquals("87M plays", plays(87_000_000))
        assertEquals(catalog.songs.size, catalog.songs.map { it.id }.toSet().size)
        assertTrue(catalog.playlists.isNotEmpty())
        assertEquals(catalog.songs.size, catalog.artists.sumOf { it.songs.size })
    }

    @Test
    fun songsSurviveSaving() {
        assertEquals(catalog.songs, Song.listFromJson(Song.listToJson(catalog.songs)))
        val found = Song("yt-x", "T", "A", "", listOf("x"), art = "https://example.com/a")
        assertEquals(listOf(found), Song.listFromJson(Song.listToJson(listOf(found))))
    }

    @Test
    fun searchMatchesTitleAndArtistTogether() {
        val hits = catalog.search("sabin komal")
        assertEquals("Komal Tyo Timro", hits.single().title)
        assertTrue(catalog.search("  ").isEmpty())
    }

    @Test
    fun groupsFeaturedSongsUnderTheMainArtist() {
        assertEquals("Sushant KC", Song("a", "t", "Sushant KC ft. Jhuma Limbu", "ne", listOf("v")).mainArtist)
    }

    @Test
    fun readsListsAndLinks() {
        assertEquals(listOf(SpotifyTrack("Hello", "Adele", 0), SpotifyTrack("Resham Firiri", "", 0)), parseList("1. Adele - Hello\n\nResham Firiri\n"))
        assertEquals(
            listOf(SpotifyTrack("Hello, \"again\"", "Adele", 0)),
            parseList("Track URI,Track Name,Artist Name(s)\nx,\"Hello, \"\"again\"\"\",Adele\n"),
        )
        assertEquals("dQw4w9WgXcQ", youtubeId("https://www.youtube.com/watch?list=x&v=dQw4w9WgXcQ&t=3"))
        assertEquals("dQw4w9WgXcQ", youtubeId("https://youtu.be/dQw4w9WgXcQ?si=1"))
        assertEquals(null, youtubeId("sabin rai"))
    }
}
