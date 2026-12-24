@file:Suppress("PropertyName")

package dev.spotube.jellyfin

import kotlinx.serialization.Serializable

// The parts of Jellyfin's answers that are used here, under Jellyfin's own names.

@Serializable
data class AuthResult(val AccessToken: String, val User: JellyfinUser)

@Serializable
data class JellyfinUser(val Id: String, val Name: String, val PrimaryImageTag: String? = null)

@Serializable
data class Items(val Items: List<Item> = emptyList(), val TotalRecordCount: Int = 0)

@Serializable
data class NameId(val Name: String = "", val Id: String)

@Serializable
data class UserData(val IsFavorite: Boolean = false, val PlayCount: Int = 0)

@Serializable
data class MediaStream(
    val Type: String = "",
    val Codec: String? = null,
    val BitRate: Int? = null,
    val SampleRate: Int? = null,
    val Channels: Int? = null,
)

@Serializable
data class MediaSource(
    val Id: String,
    val Container: String? = null,
    val Bitrate: Int? = null,
    val MediaStreams: List<MediaStream> = emptyList(),
)

@Serializable
data class Item(
    val Id: String,
    val Name: String = "",
    val Type: String = "",
    val Artists: List<String> = emptyList(),
    val ArtistItems: List<NameId> = emptyList(),
    val AlbumArtists: List<NameId> = emptyList(),
    val Album: String? = null,
    val AlbumId: String? = null,
    val AlbumPrimaryImageTag: String? = null,
    val ImageTags: Map<String, String> = emptyMap(),
    val RunTimeTicks: Long? = null,
    val IndexNumber: Int? = null,
    val ParentIndexNumber: Int? = null,
    val ProductionYear: Int? = null,
    val PremiereDate: String? = null,
    val Genres: List<String> = emptyList(),
    val Overview: String? = null,
    val ProviderIds: Map<String, String> = emptyMap(),
    val UserData: UserData? = null,
    val ChildCount: Int? = null,
    val SongCount: Int? = null,
    val MediaSources: List<MediaSource> = emptyList(),
    val MediaType: String? = null,
    val PlaylistItemId: String? = null,
)

@Serializable
data class LyricCue(val Text: String = "", val Start: Long? = null)

@Serializable
data class Lyrics(val Lyrics: List<LyricCue> = emptyList())
