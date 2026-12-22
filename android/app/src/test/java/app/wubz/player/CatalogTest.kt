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
}
