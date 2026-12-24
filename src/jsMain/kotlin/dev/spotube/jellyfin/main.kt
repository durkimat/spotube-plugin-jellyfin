package dev.spotube.jellyfin

import app.cash.zipline.Zipline
import org.spotube.plugin_interfaces.core.runPluginInitialized
import org.spotube.plugin_interfaces.host_apis.HttpClientAPI
import org.spotube.plugin_interfaces.host_apis.HttpClientAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.host_apis.PersistedStorageAPI
import org.spotube.plugin_interfaces.host_apis.PersistedStorageAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.host_apis.SystemInformationAPI
import org.spotube.plugin_interfaces.host_apis.SystemInformationAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.host_apis.WebViewAPI
import org.spotube.plugin_interfaces.host_apis.WebViewAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioAPI
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.core.CoreAPI
import org.spotube.plugin_interfaces.plugin_apis.core.CoreAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.lyrics.LyricsAPI
import org.spotube.plugin_interfaces.plugin_apis.lyrics.LyricsAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.metadata.album.MetadataAlbumAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.album.MetadataAlbumAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.metadata.artist.MetadataArtistAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.artist.MetadataArtistAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.metadata.browse.MetadataBrowseAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.browse.MetadataBrowseAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.metadata.playlist.MetadataPlaylistAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.playlist.MetadataPlaylistAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSearchAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.search.MetadataSearchAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrackAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrackAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.metadata.user.MetadataUserAPI
import org.spotube.plugin_interfaces.plugin_apis.metadata.user.MetadataUserAPI_SERVICE_NAME
import org.spotube.plugin_interfaces.plugin_apis.scrobble.ScrobbleAPI
import org.spotube.plugin_interfaces.plugin_apis.scrobble.ScrobbleAPI_SERVICE_NAME

private val zipline by lazy { Zipline.get() }

@OptIn(ExperimentalJsExport::class)
@JsExport
fun main() = runPluginInitialized {
    val http = zipline.take<HttpClientAPI>(HttpClientAPI_SERVICE_NAME)
    val storage = zipline.take<PersistedStorageAPI>(PersistedStorageAPI_SERVICE_NAME)
    val webView = zipline.take<WebViewAPI>(WebViewAPI_SERVICE_NAME)
    val system = zipline.take<SystemInformationAPI>(SystemInformationAPI_SERVICE_NAME)

    val client = JellyfinClient(http, storage, runCatching { system.getOperatingSystem() }.getOrDefault("Spotube"))
    val library = Library(client)

    zipline.bind<CoreAPI>(CoreAPI_SERVICE_NAME, JellyfinCore(client, webView, client.session() != null))
    zipline.bind<AudioAPI>(AudioAPI_SERVICE_NAME, JellyfinAudio(library))
    zipline.bind<LyricsAPI>(LyricsAPI_SERVICE_NAME, JellyfinLyrics(library))
    zipline.bind<ScrobbleAPI>(ScrobbleAPI_SERVICE_NAME, JellyfinScrobble(library))
    zipline.bind<MetadataAlbumAPI>(MetadataAlbumAPI_SERVICE_NAME, JellyfinAlbums(library))
    zipline.bind<MetadataArtistAPI>(MetadataArtistAPI_SERVICE_NAME, JellyfinArtists(library))
    zipline.bind<MetadataBrowseAPI>(MetadataBrowseAPI_SERVICE_NAME, JellyfinBrowse(library))
    zipline.bind<MetadataPlaylistAPI>(MetadataPlaylistAPI_SERVICE_NAME, JellyfinPlaylists(library))
    zipline.bind<MetadataSearchAPI>(MetadataSearchAPI_SERVICE_NAME, JellyfinSearch(library))
    zipline.bind<MetadataTrackAPI>(MetadataTrackAPI_SERVICE_NAME, JellyfinTracks(library))
    zipline.bind<MetadataUserAPI>(MetadataUserAPI_SERVICE_NAME, JellyfinUsers(library))
}
