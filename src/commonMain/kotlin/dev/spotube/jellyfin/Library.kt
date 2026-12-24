package dev.spotube.jellyfin

/** The questions asked of the server, in one place. */
class Library(val client: JellyfinClient) {
    private val fields = "Genres,Overview,ProviderIds,ChildCount,MediaSources,PrimaryImageAspectRatio"

    suspend fun mapping() = Mapping(client.require())

    private fun decode(text: String): Items = json.decodeFromString(Items.serializer(), text)

    /** Items of one kind, searched through the whole library. */
    suspend fun items(
        type: String?,
        offset: Int = 0,
        limit: Int = 30,
        vararg more: Pair<String, Any?>,
    ): Items {
        val user = client.require().userId
        return decode(
            client.get(
                "/Items" + query(
                    "userId" to user, "includeItemTypes" to type, "recursive" to true,
                    "startIndex" to offset, "limit" to limit, "fields" to fields, "enableTotalRecordCount" to true,
                    *more,
                )
            )
        )
    }

    suspend fun byIds(ids: List<String>): List<Item> {
        if (ids.isEmpty()) return emptyList()
        // In batches, so the address doesn't grow too long for the server.
        val found = ids.chunked(50).flatMap { batch ->
            items(null, 0, batch.size, "ids" to batch.joinToString(",")).Items
        }.associateBy { it.Id }
        return ids.mapNotNull { found[it] }
    }

    suspend fun item(id: String): Item =
        byIds(listOf(id)).firstOrNull() ?: throw JellyfinException("That is no longer on your server")

    suspend fun albumArtists(offset: Int, limit: Int, vararg more: Pair<String, Any?>): Items {
        val user = client.require().userId
        return decode(
            client.get(
                "/Artists/AlbumArtists" + query(
                    "userId" to user, "startIndex" to offset, "limit" to limit, "fields" to fields,
                    "enableTotalRecordCount" to true, *more,
                )
            )
        )
    }

    suspend fun similarArtists(id: String, limit: Int): List<Item> {
        val user = client.require().userId
        return decode(client.get("/Artists/${encode(id)}/Similar" + query("userId" to user, "limit" to limit))).Items
    }

    suspend fun instantMix(id: String, limit: Int): List<Item> {
        val user = client.require().userId
        return decode(
            client.get("/Items/${encode(id)}/InstantMix" + query("userId" to user, "limit" to limit, "fields" to fields))
        ).Items
    }

    suspend fun playlistItems(id: String, offset: Int, limit: Int): Items {
        val user = client.require().userId
        return decode(
            client.get(
                "/Playlists/${encode(id)}/Items" +
                    query("userId" to user, "startIndex" to offset, "limit" to limit, "fields" to fields)
            )
        )
    }

    suspend fun favourite(ids: List<String>, wanted: Boolean) {
        val user = client.require().userId
        ids.forEach {
            val path = "/UserFavoriteItems/${encode(it)}" + query("userId" to user)
            if (wanted) client.post(path) else client.delete(path)
        }
    }

    suspend fun isFavourite(ids: List<String>): List<Boolean> {
        val favourite = byIds(ids).associate { it.Id to (it.UserData?.IsFavorite == true) }
        return ids.map { favourite[it] == true }
    }
}
