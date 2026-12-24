package dev.spotube.jellyfin

import kotlinx.coroutines.runBlocking
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioSource
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioStream
import org.spotube.plugin_interfaces.plugin_apis.metadata.browse.MetadataBrowseItem
import org.spotube.plugin_interfaces.plugin_apis.scrobble.ScrobbleTrack
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Runs against a throwaway Jellyfin holding the test tones described in the README.
 * Skipped unless JELLYFIN_URL, JELLYFIN_USER and JELLYFIN_PASSWORD are set.
 */
class ServerTest {
    private fun server(block: suspend (JellyfinClient, Library) -> Unit) {
        val url = System.getenv("JELLYFIN_URL") ?: return println("No server given; skipped")
        runBlocking {
            val client = JellyfinClient(Http(), Storage(), "test")
            client.signIn(url, System.getenv("JELLYFIN_USER"), System.getenv("JELLYFIN_PASSWORD"))
            block(client, Library(client))
        }
    }

    @Test
    fun `a wrong password is refused`() {
        val url = System.getenv("JELLYFIN_URL") ?: return
        runBlocking {
            val client = JellyfinClient(Http(), Storage(), "test")
            val error = assertFailsWith<JellyfinException> { client.signIn(url, System.getenv("JELLYFIN_USER"), "wrong") }
            assertEquals("Wrong user name or password", error.message)
            assertEquals(null, client.session())
        }
    }

    @Test
    fun `search, albums and artists`() = server { _, library ->
        val search = JellyfinSearch(library)
        val track = search.searchTracks("Sine of", null).items.single().data
        assertEquals("Sine of the Times", track.title)
        assertEquals("Tone Testers", track.artists.single().name)
        assertEquals("First Signals", track.album?.title)
        assertEquals(60_000, track.durationMs / 100 * 100)

        val albums = JellyfinAlbums(library)
        val tracks = albums.getAlbumTracks(track.album!!.id, null).items
        assertEquals(listOf("Sine of the Times", "Middle A", "Higher Ground Wave"), tracks.map { it.title })
        assertEquals("First Signals", albums.getAlbum(track.album!!.id).title)

        val artists = JellyfinArtists(library)
        val artist = search.searchArtists("Tone Test", null).items.single().data
        val overview = artists.artistOverview(artist.id)
        assertEquals(setOf("First Signals", "Second Harmonic"), overview.albums.items.map { it.title }.toSet())
        assertEquals("Second Harmonic", overview.albums.items.first().title)
        assertEquals(5, overview.top10Tracks.size)
        assertEquals("Square Deal", search.searchAlbums("Square", null).items.single().data.title)
    }

    @Test
    fun `favourites are the saved library`() = server { _, library ->
        val tracks = JellyfinTracks(library)
        val albums = JellyfinAlbums(library)
        val artists = JellyfinArtists(library)
        val search = JellyfinSearch(library)
        val track = search.searchTracks("Middle A", null).items.single().data
        tracks.saveTracks(listOf(track.id))
        albums.saveAlbums(listOf(track.album!!.id))
        artists.saveArtists(listOf(track.artists[0].id))
        assertEquals(listOf(true), tracks.isSavedTracks(listOf(track.id)))
        assertTrue(tracks.savedTracks(null).items.any { it.id == track.id })
        assertTrue(albums.savedAlbums(null).items.any { it.id == track.album!!.id })
        assertTrue(artists.savedArtists(null).items.any { it.id == track.artists[0].id })
        tracks.removeSavedTracks(listOf(track.id))
        albums.removeSavedAlbums(listOf(track.album!!.id))
        artists.removeSavedArtists(listOf(track.artists[0].id))
        assertEquals(listOf(false), tracks.isSavedTracks(listOf(track.id)))
    }

    @Test
    fun `playlists can be made, filled, emptied and deleted`() = server { _, library ->
        val playlists = JellyfinPlaylists(library)
        val songs = library.items("Audio", 0, 3).Items.map { it.Id }
        val made = playlists.createPlaylist("Plugin test", null, false, false, "", songs.take(1))
        try {
            playlists.addTracksToPlaylist(made.id, songs.drop(1))
            assertEquals(songs, playlists.getPlaylistTracks(made.id, null).items.map { it.id })
            assertTrue(playlists.savedPlaylists(null).items.any { it.id == made.id })
            playlists.removeTracksFromPlaylist(made.id, listOf(songs[1]))
            assertEquals(listOf(songs[0], songs[2]), playlists.getPlaylistTracks(made.id, null).items.map { it.id })
            assertEquals("Renamed", playlists.updatePlaylist(made.id, "Renamed", null, null, null, null, null).title)
            assertEquals(2, playlists.getPlaylistTracks(made.id, null).items.size)
        } finally {
            playlists.deletePlaylist(made.id)
        }
        assertFalse(playlists.savedPlaylists(null).items.any { it.id == made.id })
    }

    @Test
    fun `will not delete a song through the playlist call`() = server { _, library ->
        val song = library.items("Audio", 0, 1).Items.single()
        assertFailsWith<JellyfinException> { JellyfinPlaylists(library).deletePlaylist(song.Id) }
        assertNotNull(library.item(song.Id))
    }

    @Test
    fun `streams play, both the file and a smaller copy`() = server { _, library ->
        val audio = JellyfinAudio(library)
        val track = JellyfinSearch(library).searchTracks("Higher Ground", null).items.single().data
        val source = audio.getStreamsByTrack(track).single() as AudioSource.Streamed
        assertEquals(1f, source.confidence)
        val original = source.streams.first() as AudioStream.Lossless
        assertEquals("flac", original.codec)
        val smaller = source.streams.first { it is AudioStream.Lossy && it.bitrate == 128_000 }
        fun bytes(url: String) = URI(url).toURL().readBytes()
        assertEquals("fLaC", bytes(original.url).copyOf(4).decodeToString())
        val mp3 = bytes(smaller.url)
        assertTrue(mp3.size in 400_000..900_000, "a 40 second 128k copy was ${mp3.size} bytes")

        // The same song as another service would describe it.
        val elsewhere = track.copy(id = "somewhere-else", title = "Higher Ground Wave - 2020 Remaster", album = null)
        assertEquals(source.id, (audio.getStreamsByTrack(elsewhere).first() as AudioSource.Streamed).id)
        val stranger = elsewhere.copy(artists = listOf(track.artists[0].copy(name = "Somebody Else")))
        assertTrue(audio.getStreamsByTrack(stranger).isEmpty())
    }

    @Test
    fun `radio, browsing, lyrics, play counts and signing out`() = server { client, library ->
        val search = JellyfinSearch(library)
        val track = search.searchTracks("Sine of", null).items.single().data

        val mix = JellyfinTracks(library).recommendationsBasedOnTracks(listOf(track.id), 4)
        assertTrue(mix.isNotEmpty() && mix.none { it.id == track.id })

        val browse = JellyfinBrowse(library)
        assertTrue(browse.featured().any { it is MetadataBrowseItem.Album })
        val genre = browse.genres().first { it.name == "Rock" }
        assertEquals(listOf("Albums", "Artists", "Songs"), browse.list(genre.id, null).items.map { it.title })

        val lyrics = assertNotNull(JellyfinLyrics(library).getLyrics(track))
        assertEquals(listOf(0L, 10_000L, 20_000L), lyrics.syncedLyrics?.map { it.time })

        val before = library.item(track.id).UserData?.PlayCount ?: 0
        JellyfinScrobble(library).scrobble(
            ScrobbleTrack(0, track.id, "", null, track.title, "Tone Testers", null, "jellyfin")
        )
        assertEquals(before + 1, library.item(track.id).UserData?.PlayCount)

        assertEquals("tester", JellyfinUsers(library).getUser("")?.username)
        client.signOut()
        assertEquals(null, client.session())
        assertTrue(JellyfinAudio(library).getStreamsByTrack(track).isEmpty())
    }
}
