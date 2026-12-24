package dev.spotube.jellyfin

import org.spotube.plugin_interfaces.plugin_apis.audio.AudioStream
import org.spotube.plugin_interfaces.plugin_apis.metadata.artist.MetadataArtist
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.PaginationStrategy
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnitTest {
    private fun wanted(title: String, artist: String, ms: Long = 200_000) = MetadataTrack(
        "x", title, ms, null, null, listOf(MetadataArtist.Basic("a", artist, emptyList(), null)),
        null, null, null, null, null, null,
    )

    private fun have(title: String, artist: String, ms: Long = 200_000) =
        Item("i", title, "Audio", Artists = listOf(artist), RunTimeTicks = ms * 10_000)

    @Test
    fun `matches the same song written differently`() {
        assertTrue(confidence(wanted("Song - Remastered 2011", "The Band"), have("Song", "The Band")) > 0.8f)
        assertTrue(confidence(wanted("Song (feat. Someone)", "A & B"), have("Song", "A and B")) > 0.8f)
    }

    @Test
    fun `never matches another artist or another song`() {
        assertEquals(0f, confidence(wanted("Song", "The Band"), have("Song", "Tribute Act")))
        assertEquals(0f, confidence(wanted("Song", "The Band"), have("Song Two", "The Band")))
    }

    @Test
    fun `tidies a typed address`() {
        assertEquals("http://myserver:8096", serverAddress(" myserver:8096/ "))
        assertEquals("https://music.example.com/jellyfin", serverAddress("https://music.example.com/jellyfin/"))
    }

    @Test
    fun `encodes queries`() = assertEquals("?a=x%20%26%20y&b=%C3%A9", query("a" to "x & y", "b" to "é", "c" to null))

    @Test
    fun `pages until there is nothing more`() {
        assertEquals(PaginationStrategy.Offset(2, 2), Page(0, 2).result(listOf(1, 2), 3).nextPagination)
        assertNull(Page(2, 2).result(listOf(3), 3).nextPagination)
    }

    @Test
    fun `never upscales a lossy file`() {
        val session = Session("http://s", "t", "u", "n")
        val item = Item(
            "i", MediaSources = listOf(
                MediaSource("i", "mp3", MediaStreams = listOf(MediaStream("Audio", "mp3", 192_000, 44_100, 2)))
            ),
        )
        assertEquals(listOf(192_000, 128_000), streams(session, item).map { (it as AudioStream.Lossy).bitrate })
    }
}
