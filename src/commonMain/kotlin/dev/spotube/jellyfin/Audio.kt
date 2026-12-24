package dev.spotube.jellyfin

import org.spotube.plugin_interfaces.plugin_apis.audio.AudioAPI
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioFormat
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioQuality
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioSource
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioStream
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrack
import kotlin.math.abs

private val LOSSLESS = setOf("flac", "alac", "wav", "pcm_s16le", "pcm_s24le", "ape", "wavpack", "aiff", "tta")
private val TRANSCODE_BITRATES = listOf(320_000, 256_000, 192_000, 128_000)
private const val MATCH = 0.6f

/** Lower case, without accents' punctuation, brackets or "feat." tails, for comparing names. */
fun plain(name: String): String = name.lowercase()
    .replace(Regex("""[(\[].*?[)\]]"""), " ")
    .replace(Regex("""\b(feat|ft)\.? .*"""), " ")
    .replace(Regex("""\s-\s.*(remaster|version|edit|mono|stereo).*"""), " ")
    .replace("&", "and")
    .filter { it.isLetterOrDigit() }

/**
 * How sure we are that a song on the server is the one asked for, from 0 to 1.
 * The name and an artist must both agree: playing the wrong song is worse than playing none.
 */
fun confidence(wanted: MetadataTrack, item: Item): Float {
    val title = plain(wanted.title)
    if (title.isEmpty() || plain(item.Name) != title) return 0f
    val theirs = (item.Artists + item.AlbumArtists.map { it.Name }).map(::plain).filter { it.isNotEmpty() }
    val ours = wanted.artists.map { plain(it.name) }.filter { it.isNotEmpty() }
    if (ours.isEmpty() || ours.none { it in theirs }) return 0f
    var score = 0.7f
    if (wanted.album?.title?.let(::plain) == item.Album?.let(::plain)) score += 0.15f
    val length = (item.RunTimeTicks ?: 0) / Mapping.TICKS_PER_MS
    if (wanted.durationMs > 0 && length > 0) {
        val apart = abs(wanted.durationMs - length)
        if (apart < 5_000) score += 0.14f
        // A very different length usually means a live or extended take.
        else if (apart > 30_000) score -= 0.2f
    }
    return score
}

/** The file as it is, and smaller copies the server makes on the way. */
fun streams(session: Session, item: Item): List<AudioStream> {
    val source = item.MediaSources.firstOrNull() ?: return emptyList()
    val audio = source.MediaStreams.firstOrNull { it.Type == "Audio" } ?: return emptyList()
    val codec = audio.Codec?.lowercase() ?: return emptyList()
    val container = source.Container?.substringBefore(',')?.lowercase() ?: codec
    val base = "${session.server}/Audio/${item.Id}/stream"
    val original = base + query("static" to true, "mediaSourceId" to source.Id, "ApiKey" to session.token)
    val bitrate = audio.BitRate ?: source.Bitrate ?: 0
    val lossless = codec in LOSSLESS
    val first = if (lossless) {
        AudioStream.Lossless(
            url = original, codec = codec, container = container,
            sampleRate = audio.SampleRate ?: 44_100, channels = audio.Channels ?: 2,
        )
    } else {
        AudioStream.Lossy(url = original, codec = codec, container = container, bitrate = bitrate)
    }
    // Never re-encode a lossy file into something bigger than it already is.
    val smaller = TRANSCODE_BITRATES.filter { lossless || bitrate == 0 || it < bitrate - 8_000 }.map { rate ->
        AudioStream.Lossy(
            url = "$base.mp3" + query(
                "audioCodec" to "mp3", "audioBitRate" to rate, "mediaSourceId" to source.Id, "ApiKey" to session.token,
            ),
            codec = "mp3", container = "mp3", bitrate = rate,
        )
    }
    return listOf(first) + smaller
}

class JellyfinAudio(private val library: Library) : AudioAPI {
    override val supportedQualities: List<AudioFormat> = listOf(
        AudioFormat(
            "flac", "flac",
            listOf(AudioQuality.Lossless(44_100, 2), AudioQuality.Lossless(48_000, 2), AudioQuality.Lossless(96_000, 2)),
        ),
        AudioFormat("mp3", "mp3", TRANSCODE_BITRATES.reversed().map { AudioQuality.Lossy(it) }),
    )

    private suspend fun source(item: Item, confidence: Float): AudioSource.Streamed {
        val session = library.client.require()
        return AudioSource.Streamed(
            id = item.Id, title = item.Name, artist = item.Artists.joinToString().ifBlank { null },
            album = item.Album, thumbnails = library.mapping().track(item).thumbnails.orEmpty(),
            externalUri = null, confidence = confidence, streams = streams(session, item),
        )
    }

    override suspend fun getStreamsByTrack(track: MetadataTrack): List<AudioSource> {
        // Signed out: offer nothing, so another source can be tried.
        if (library.client.session() == null) return emptyList()

        // A song picked from this server's own library is known exactly.
        if (track.id.length == 32 && track.id.all { it in "0123456789abcdef" }) {
            val own = library.byIds(listOf(track.id)).firstOrNull { it.Type == "Audio" }
            if (own != null) return listOf(source(own, 1f))
        }

        // The server's search wants the words as they are written, without the extras.
        val title = track.title.substringBefore(" - ").substringBefore(" (").trim().ifBlank { track.title }
        return library.items("Audio", 0, 40, "searchTerm" to title).Items
            .map { it to confidence(track, it) }
            .filter { it.second >= MATCH }
            .sortedByDescending { it.second }
            .take(5)
            .map { source(it.first, it.second) }
    }

    override suspend fun getStreamsOfAudioSource(source: AudioSource.Basic): List<AudioSource.Streamed> {
        val item = library.byIds(listOf(source.id)).firstOrNull() ?: return emptyList()
        return listOf(source(item, source.confidence))
    }

    /** Choosing a different file by hand. */
    override suspend fun search(query: String): List<AudioSource> =
        library.items("Audio", 0, 20, "searchTerm" to query).Items.map { source(it, 0.5f) }
}
