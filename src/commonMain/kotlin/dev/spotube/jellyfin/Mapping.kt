package dev.spotube.jellyfin

import org.spotube.plugin_interfaces.plugin_apis.metadata.album.MetadataAlbum
import org.spotube.plugin_interfaces.plugin_apis.metadata.album.MetadataAlbumType
import org.spotube.plugin_interfaces.plugin_apis.metadata.artist.MetadataArtist
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.PaginationResult
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.PaginationStrategy
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.Thumbnail
import org.spotube.plugin_interfaces.plugin_apis.metadata.playlist.MetadataPlaylist
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrack
import org.spotube.plugin_interfaces.plugin_apis.metadata.user.MetadataUser

private const val IMAGE = 600

/** Turns Jellyfin's items into what Spotube shows. */
class Mapping(private val session: Session) {
    private fun image(id: String, tag: String?): List<Thumbnail> = if (tag == null) emptyList() else listOf(
        Thumbnail(
            "${session.server}/Items/$id/Images/Primary${query("fillWidth" to IMAGE, "fillHeight" to IMAGE, "tag" to tag)}",
            IMAGE, IMAGE,
        )
    )

    private fun images(item: Item) = image(item.Id, item.ImageTags["Primary"])

    private fun link(id: String) = "${session.server}/web/#/details?id=$id"

    private fun artists(list: List<NameId>) =
        list.map { MetadataArtist.Basic(it.Id, it.Name, emptyList(), link(it.Id)) }

    fun artist(item: Item) = MetadataArtist.Basic(item.Id, item.Name, images(item), link(item.Id))

    fun artistDetailed(item: Item) = MetadataArtist.Detailed(
        genres = item.Genres, biography = item.Overview?.ifBlank { null }, followersCount = null,
        id = item.Id, name = item.Name, thumbnails = images(item), externalUri = link(item.Id),
    )

    private fun albumType(item: Item) = when {
        item.ChildCount == 1 || item.SongCount == 1 -> MetadataAlbumType.Single
        else -> MetadataAlbumType.Album
    }

    private fun released(item: Item): String? = item.PremiereDate?.take(10) ?: item.ProductionYear?.toString()

    fun album(item: Item) = MetadataAlbum.Detailed(
        releaseDate = released(item), genres = item.Genres,
        trackCount = item.ChildCount ?: item.SongCount ?: 0,
        id = item.Id, title = item.Name, description = item.Overview?.ifBlank { null },
        thumbnails = images(item), albumType = albumType(item),
        artists = artists(item.AlbumArtists.ifEmpty { item.ArtistItems }), externalUri = link(item.Id),
    )

    fun albumBasic(item: Item) = album(item).let {
        MetadataAlbum.Basic(it.id, it.title, it.description, it.thumbnails, it.albumType, it.artists, it.externalUri)
    }

    fun track(item: Item): MetadataTrack {
        val cover = item.AlbumId?.let { image(it, item.AlbumPrimaryImageTag) }.orEmpty().ifEmpty { images(item) }
        val by = artists(item.ArtistItems.ifEmpty { item.AlbumArtists })
        val album = item.AlbumId?.let { id ->
            MetadataAlbum.Detailed(
                releaseDate = released(item), genres = item.Genres, trackCount = 0,
                id = id, title = item.Album.orEmpty(), description = null, thumbnails = cover,
                albumType = MetadataAlbumType.Album,
                artists = artists(item.AlbumArtists.ifEmpty { item.ArtistItems }), externalUri = link(id),
            )
        }
        return MetadataTrack(
            id = item.Id, title = item.Name, durationMs = (item.RunTimeTicks ?: 0) / TICKS_PER_MS,
            trackNumber = item.IndexNumber, discNumber = item.ParentIndexNumber, artists = by, album = album,
            thumbnails = cover, explicit = null, popularity = null, isrcCode = null, externalUri = link(item.Id),
        )
    }

    fun me() = MetadataUser(session.userId, session.userName, session.userName, emptyList(), null)

    fun playlist(item: Item) = MetadataPlaylist(
        id = item.Id, title = item.Name, description = item.Overview?.ifBlank { null },
        thumbnails = images(item), trackCount = item.ChildCount ?: item.SongCount ?: 0,
        externalUri = link(item.Id), owner = me(),
    )

    companion object {
        const val TICKS_PER_MS = 10_000L
    }
}

/** Jellyfin pages by position, so that is the only kind of page asked for or handed back. */
data class Page(val offset: Int, val limit: Int) {
    fun <T> result(items: List<T>, total: Int): PaginationResult<T> {
        val next = offset + items.size
        return PaginationResult(
            items = items, totalCount = total,
            nextPagination = if (items.isNotEmpty() && next < total) PaginationStrategy.Offset(next, limit) else null,
        )
    }

    companion object {
        fun of(strategy: PaginationStrategy?, limit: Int = 30): Page = when (strategy) {
            is PaginationStrategy.Offset -> Page(strategy.offset, strategy.limit)
            is PaginationStrategy.Page -> Page(strategy.page * strategy.pageSize, strategy.pageSize)
            else -> Page(0, limit)
        }
    }
}
