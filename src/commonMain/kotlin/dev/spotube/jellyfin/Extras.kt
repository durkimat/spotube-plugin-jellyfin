package dev.spotube.jellyfin

import org.spotube.plugin_interfaces.plugin_apis.lyrics.LyricsAPI
import org.spotube.plugin_interfaces.plugin_apis.lyrics.LyricsLine
import org.spotube.plugin_interfaces.plugin_apis.lyrics.LyricsResponse
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrack
import org.spotube.plugin_interfaces.plugin_apis.scrobble.ScrobbleAPI
import org.spotube.plugin_interfaces.plugin_apis.scrobble.ScrobbleTrack
import kotlin.time.Clock

/** The server's copy of a song that may have come from somewhere else. */
private suspend fun Library.find(id: String, title: String, artist: String): Item? {
    if (client.session() == null) return null
    byIds(listOf(id).filter { it.length == 32 && it.all { c -> c in "0123456789abcdef" } })
        .firstOrNull { it.Type == "Audio" }?.let { return it }
    return items("Audio", 0, 40, "searchTerm" to title).Items.firstOrNull { item ->
        plain(item.Name) == plain(title) && item.Artists.any { plain(it) == plain(artist) }
    }
}

class JellyfinLyrics(private val library: Library) : LyricsAPI {
    override suspend fun getLyrics(track: MetadataTrack): LyricsResponse? {
        val item = library.find(track.id, track.title, track.artists.firstOrNull()?.name.orEmpty()) ?: return null
        // The server answers "not found" for a song without lyrics.
        val lines = runCatching {
            json.decodeFromString(Lyrics.serializer(), library.client.get("/Audio/${item.Id}/Lyrics")).Lyrics
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val timed = lines.mapNotNull { line -> line.Start?.let { LyricsLine(it / Mapping.TICKS_PER_MS, line.Text) } }
        return LyricsResponse(
            syncedLyrics = timed.takeIf { it.size == lines.size },
            plainLyrics = lines.joinToString("\n") { it.Text },
        )
    }
}

/** Keeps Jellyfin's play counts and "recently played" up to date. */
class JellyfinScrobble(private val library: Library) : ScrobbleAPI {
    override suspend fun scrobble(track: ScrobbleTrack) {
        val item = library.find(track.trackId, track.trackName, track.artistName) ?: return
        val user = library.client.require().userId
        // Without a date Jellyfin only marks the song played, and the count stays where it was.
        library.client.post("/UserPlayedItems/${item.Id}" + query("userId" to user, "datePlayed" to Clock.System.now()))
    }
}
