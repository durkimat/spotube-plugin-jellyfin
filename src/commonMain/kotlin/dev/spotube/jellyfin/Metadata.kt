package dev.spotube.jellyfin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.spotube.plugin_interfaces.plugin_apis.metadata.album.MetadataAlbum
import org.spotube.plugin_interfaces.plugin_apis.metadata.album.MetadataAlbumAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.artist.MetadataArtist
import org.spotube.plugin_interfaces.plugin_apis.metadata.artist.MetadataArtistAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.artist.MetadataArtistOverview
import org.spotube.plugin_interfaces.plugin_apis.metadata.browse.MetadataBrowseAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.browse.MetadataBrowseGenre
import org.spotube.plugin_interfaces.plugin_apis.metadata.browse.MetadataBrowseItem
import org.spotube.plugin_interfaces.plugin_apis.metadata.browse.MetadataBrowseSection
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.PaginationResult
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.PaginationStrategy
import org.spotube.plugin_interfaces.plugin_apis.metadata.playlist.MetadataPlaylist
import org.spotube.plugin_interfaces.plugin_apis.metadata.playlist.MetadataPlaylistAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSearchAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSearchResult
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSupportedSearchType
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrack
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrackAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.user.MetadataUser
import org.spotube.plugin_interfaces.plugin_apis.metadata.user.MetadataUserAPI

private const val AUDIO = "Audio"
private const val ALBUM = "MusicAlbum"
private const val ARTIST = "MusicArtist"
private const val PLAYLIST = "Playlist"

/** Favourites are the library: what you star in Jellyfin is what Spotube calls saved. */
private val favourites = "isFavorite" to true
private val byName = "sortBy" to "SortName"
private val newest = arrayOf<Pair<String, Any?>>("sortBy" to "DateCreated", "sortOrder" to "Descending")
private val inOrder = "sortBy" to "ParentIndexNumber,IndexNumber,SortName"

class JellyfinTracks(private val library: Library) : MetadataTrackAPI {
    override suspend fun getTrack(id: String): MetadataTrack = library.mapping().track(library.item(id))

    override suspend fun savedTracks(pagination: PaginationStrategy?): PaginationResult<MetadataTrack> {
        val page = Page.of(pagination, 50)
        val found = library.items(AUDIO, page.offset, page.limit, favourites, byName)
        return page.result(found.Items.map(library.mapping()::track), found.TotalRecordCount)
    }

    override suspend fun isSavedTracks(ids: List<String>) = library.isFavourite(ids)
    override suspend fun saveTracks(ids: List<String>) = library.favourite(ids, true)
    override suspend fun removeSavedTracks(ids: List<String>) = library.favourite(ids, false)

    /** Jellyfin's own "instant mix", taken in turn from each song it starts from. */
    override suspend fun recommendationsBasedOnTracks(seedTrackIds: List<String>, limit: Int): List<MetadataTrack> {
        val mixes = seedTrackIds.take(5).map { seed -> runCatching { library.instantMix(seed, limit) }.getOrDefault(emptyList()) }
        val longest = mixes.maxOfOrNull { it.size } ?: 0
        val mapping = library.mapping()
        return (0 until longest).asSequence()
            .flatMap { i -> mixes.asSequence().mapNotNull { it.getOrNull(i) } }
            .filter { it.Type == AUDIO && it.Id !in seedTrackIds }
            .distinctBy { it.Id }
            .take(limit)
            .map(mapping::track)
            .toList()
    }
}

class JellyfinAlbums(private val library: Library) : MetadataAlbumAPI {
    override suspend fun getAlbum(id: String): MetadataAlbum.Detailed = library.mapping().album(library.item(id))

    override suspend fun getTrackAlbum(track: MetadataTrack): MetadataAlbum.Detailed =
        getAlbum(track.album?.id ?: library.item(track.id).AlbumId ?: throw JellyfinException("That song has no album"))

    override suspend fun getAlbumTracks(id: String, pagination: PaginationStrategy?): PaginationResult<MetadataTrack> {
        val page = Page.of(pagination, 100)
        val found = library.items(AUDIO, page.offset, page.limit, "parentId" to id, inOrder)
        return page.result(found.Items.map(library.mapping()::track), found.TotalRecordCount)
    }

    override suspend fun savedAlbums(pagination: PaginationStrategy?): PaginationResult<MetadataAlbum.Detailed> {
        val page = Page.of(pagination)
        val found = library.items(ALBUM, page.offset, page.limit, favourites, byName)
        return page.result(found.Items.map(library.mapping()::album), found.TotalRecordCount)
    }

    override suspend fun isSavedAlbums(ids: List<String>) = library.isFavourite(ids)
    override suspend fun saveAlbums(ids: List<String>) = library.favourite(ids, true)
    override suspend fun removeSavedAlbums(ids: List<String>) = library.favourite(ids, false)
}

class JellyfinArtists(private val library: Library) : MetadataArtistAPI {
    override suspend fun getArtist(id: String): MetadataArtist.Detailed =
        library.mapping().artistDetailed(library.item(id))

    override suspend fun artistOverview(id: String) = MetadataArtistOverview(
        artist = getArtist(id),
        top10Tracks = getArtistTop10Tracks(id),
        albums = getArtistAlbums(id, null),
        relatedArtists = relatedArtists(id, null),
        featuredPlaylists = featuredPlaylists(id, null),
    )

    override suspend fun getArtistTop10Tracks(id: String): List<MetadataTrack> =
        library.items(AUDIO, 0, 10, "artistIds" to id, "sortBy" to "PlayCount,SortName", "sortOrder" to "Descending,Ascending")
            .Items.map(library.mapping()::track)

    override suspend fun relatedArtists(id: String, pagination: PaginationStrategy?): PaginationResult<MetadataArtist.Basic> {
        val found = library.similarArtists(id, 12).map(library.mapping()::artist)
        return PaginationResult(found, found.size, null)
    }

    override suspend fun featuredPlaylists(id: String, pagination: PaginationStrategy?): PaginationResult<MetadataPlaylist> =
        PaginationResult(emptyList(), 0, null)

    override suspend fun getArtistAlbums(id: String, pagination: PaginationStrategy?): PaginationResult<MetadataAlbum.Detailed> {
        val page = Page.of(pagination, 20)
        val found = library.items(
            ALBUM, page.offset, page.limit, "albumArtistIds" to id,
            "sortBy" to "PremiereDate,SortName", "sortOrder" to "Descending,Ascending",
        )
        return page.result(found.Items.map(library.mapping()::album), found.TotalRecordCount)
    }

    override suspend fun savedArtists(pagination: PaginationStrategy?): PaginationResult<MetadataArtist.Detailed> {
        val page = Page.of(pagination)
        val found = library.albumArtists(page.offset, page.limit, favourites, byName)
        return page.result(found.Items.map(library.mapping()::artistDetailed), found.TotalRecordCount)
    }

    override suspend fun isSavedArtists(ids: List<String>) = library.isFavourite(ids)
    override suspend fun saveArtists(ids: List<String>) = library.favourite(ids, true)
    override suspend fun removeSavedArtists(ids: List<String>) = library.favourite(ids, false)
}

class JellyfinPlaylists(private val library: Library) : MetadataPlaylistAPI {
    override suspend fun getPlaylist(id: String): MetadataPlaylist = library.mapping().playlist(library.item(id))

    override suspend fun getPlaylistTracks(id: String, pagination: PaginationStrategy?): PaginationResult<MetadataTrack> {
        val page = Page.of(pagination, 100)
        val found = library.playlistItems(id, page.offset, page.limit)
        val tracks = found.Items.filter { it.Type == AUDIO }.map(library.mapping()::track)
        // Paged by what the server returned, which can include videos that are left out here.
        val next = page.offset + found.Items.size
        val more = if (found.Items.isNotEmpty() && next < found.TotalRecordCount) {
            PaginationStrategy.Offset(next, page.limit)
        } else null
        return PaginationResult(tracks, found.TotalRecordCount, more)
    }

    override suspend fun savedPlaylists(pagination: PaginationStrategy?): PaginationResult<MetadataPlaylist> {
        val page = Page.of(pagination)
        val found = library.items(PLAYLIST, page.offset, page.limit, byName)
        val mapping = library.mapping()
        return page.result(found.Items.map(mapping::playlist), found.TotalRecordCount)
    }

    /** Every playlist you can see on your server is already in your library. */
    override suspend fun isSavedPlaylists(ids: List<String>) = ids.map { true }
    override suspend fun savePlaylists(ids: List<String>) = Unit
    override suspend fun removeSavedPlaylists(ids: List<String>) = Unit

    private fun list(ids: List<String>) = JsonArray(ids.map(::JsonPrimitive))

    override suspend fun createPlaylist(
        name: String,
        description: String?,
        isPublic: Boolean,
        isCollaborating: Boolean,
        imageBase64: String,
        trackIds: List<String>,
    ): MetadataPlaylist {
        val user = library.client.require().userId
        val answer = library.client.post("/Playlists", buildJsonObject {
            put("Name", name)
            put("Ids", list(trackIds))
            put("UserId", user)
            put("MediaType", AUDIO)
            put("IsPublic", isPublic)
        })
        val id = json.decodeFromString(NameId.serializer(), answer).Id
        return MetadataPlaylist(id, name, description, emptyList(), trackIds.size, null, library.mapping().me())
    }

    /** Jellyfin keeps a name, who can see it and the songs; it has nowhere to put the rest. */
    override suspend fun updatePlaylist(
        id: String,
        name: String?,
        description: String?,
        isPublic: Boolean?,
        isCollaborating: Boolean?,
        imageBase64: String?,
        trackIds: List<String>?,
    ): MetadataPlaylist {
        if (name != null || isPublic != null || trackIds != null) {
            library.client.post("/Playlists/${encode(id)}", buildJsonObject {
                name?.let { put("Name", it) }
                isPublic?.let { put("IsPublic", it) }
                trackIds?.let { put("Ids", list(it)) }
            })
        }
        return getPlaylist(id)
    }

    override suspend fun deletePlaylist(id: String) {
        // The same call deletes music files, so make sure this really is a playlist first.
        if (library.item(id).Type != PLAYLIST) throw JellyfinException("Only playlists can be deleted")
        library.client.delete("/Items/${encode(id)}")
    }

    override suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        val user = library.client.require().userId
        library.client.post(
            "/Playlists/${encode(playlistId)}/Items" + query("ids" to trackIds.joinToString(","), "userId" to user)
        )
    }

    override suspend fun removeTracksFromPlaylist(playlistId: String, trackIds: List<String>) {
        // Jellyfin removes by a song's place in the playlist, not by the song.
        val entries = mutableListOf<String>()
        var offset = 0
        while (true) {
            val found = library.playlistItems(playlistId, offset, 200)
            entries += found.Items.filter { it.Id in trackIds }.mapNotNull { it.PlaylistItemId }
            offset += found.Items.size
            if (found.Items.isEmpty() || offset >= found.TotalRecordCount) break
        }
        entries.chunked(50).forEach {
            library.client.delete("/Playlists/${encode(playlistId)}/Items" + query("entryIds" to it.joinToString(",")))
        }
    }
}

class JellyfinSearch(private val library: Library) : MetadataSearchAPI {
    override val supportedSearchTypes = listOf(
        MetadataSupportedSearchType.ALL,
        MetadataSupportedSearchType.TRACK,
        MetadataSupportedSearchType.ARTIST,
        MetadataSupportedSearchType.ALBUM,
        MetadataSupportedSearchType.PLAYLIST,
    )

    override suspend fun search(query: String): List<MetadataSearchResult> =
        searchTracks(query, null).items + searchArtists(query, null).items +
            searchAlbums(query, null).items + searchPlaylists(query, null).items

    private suspend fun <T> find(
        type: String,
        text: String,
        pagination: PaginationStrategy?,
        map: (Mapping, Item) -> T,
    ): PaginationResult<T> {
        val page = Page.of(pagination, 20)
        val found = library.items(type, page.offset, page.limit, "searchTerm" to text)
        val mapping = library.mapping()
        return page.result(found.Items.map { map(mapping, it) }, found.TotalRecordCount)
    }

    override suspend fun searchTracks(query: String, pagination: PaginationStrategy?) =
        find(AUDIO, query, pagination) { m, it -> MetadataSearchResult.Track(m.track(it)) }

    override suspend fun searchArtists(query: String, pagination: PaginationStrategy?) =
        find(ARTIST, query, pagination) { m, it -> MetadataSearchResult.Artist(m.artist(it)) }

    override suspend fun searchAlbums(query: String, pagination: PaginationStrategy?) =
        find(ALBUM, query, pagination) { m, it -> MetadataSearchResult.Album(m.albumBasic(it)) }

    override suspend fun searchPlaylists(query: String, pagination: PaginationStrategy?) =
        find(PLAYLIST, query, pagination) { m, it -> MetadataSearchResult.Playlist(m.playlist(it)) }

    override suspend fun searchUsers(query: String, pagination: PaginationStrategy?) =
        PaginationResult(emptyList<MetadataSearchResult.User>(), 0, null)
}

class JellyfinBrowse(private val library: Library) : MetadataBrowseAPI {
    private suspend fun albums(offset: Int, limit: Int, vararg more: Pair<String, Any?>): Pair<List<MetadataBrowseItem>, Int> {
        val found = library.items(ALBUM, offset, limit, *more)
        val mapping = library.mapping()
        return found.Items.map { MetadataBrowseItem.Album(mapping.albumBasic(it)) } to found.TotalRecordCount
    }

    private suspend fun songs(offset: Int, limit: Int, vararg more: Pair<String, Any?>): Pair<List<MetadataBrowseItem>, Int> {
        val found = library.items(AUDIO, offset, limit, *more)
        val mapping = library.mapping()
        return found.Items.map { MetadataBrowseItem.Track(mapping.track(it)) } to found.TotalRecordCount
    }

    override suspend fun featured(): List<MetadataBrowseItem> {
        val recent = albums(0, 10, *newest).first
        val played = songs(0, 10, "filters" to "IsPlayed", "sortBy" to "DatePlayed", "sortOrder" to "Descending").first
        return recent + played
    }

    override suspend fun genres(): List<MetadataBrowseGenre> {
        val user = library.client.require().userId
        val answer = library.client.get(
            "/MusicGenres" + query("userId" to user, "sortBy" to "SortName", "limit" to 100)
        )
        return json.decodeFromString(Items.serializer(), answer).Items.map { MetadataBrowseGenre(it.Id, it.Name) }
    }

    override suspend fun list(genreId: String, pagination: PaginationStrategy?): PaginationResult<MetadataBrowseSection> {
        val sections = listOf(
            MetadataBrowseSection("Albums", null, sublist(genreId, "albums", null).items, "albums"),
            MetadataBrowseSection("Artists", null, sublist(genreId, "artists", null).items, "artists"),
            MetadataBrowseSection("Songs", null, sublist(genreId, "songs", null).items, "songs"),
        ).filter { it.items.isNotEmpty() }
        return PaginationResult(sections, sections.size, null)
    }

    override suspend fun sublist(
        genreId: String,
        sectionId: String,
        pagination: PaginationStrategy?,
    ): PaginationResult<MetadataBrowseItem> {
        val page = Page.of(pagination, 20)
        val inGenre = "genreIds" to genreId
        val (items, total) = when (sectionId) {
            "albums" -> albums(page.offset, page.limit, inGenre, byName)
            "songs" -> songs(page.offset, page.limit, inGenre, byName)
            else -> {
                // Artists rarely carry genres themselves, so take the artists of the genre's albums.
                val ids = library.items(ALBUM, 0, 500, inGenre).Items
                    .flatMap { it.AlbumArtists }.map { it.Id }.distinct()
                val mapping = library.mapping()
                val found = library.byIds(ids.drop(page.offset).take(page.limit))
                found.map { MetadataBrowseItem.Artist(mapping.artist(it)) } to ids.size
            }
        }
        return page.result(items, total)
    }
}

class JellyfinUsers(private val library: Library) : MetadataUserAPI {
    override suspend fun getUser(id: String): MetadataUser? {
        if (library.client.session() == null) return null
        val me = library.mapping().me()
        return me.takeIf { id.isBlank() || id == me.id }
    }
}
