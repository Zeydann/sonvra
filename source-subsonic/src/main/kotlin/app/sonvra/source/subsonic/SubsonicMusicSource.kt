package app.sonvra.source.subsonic

import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.BrowseKind
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SearchPage
import app.sonvra.core.domain.SourceArtwork
import app.sonvra.core.domain.SourceCapabilities
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourcePlaylist
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track

/**
 * Subsonic / OpenSubsonic source. Works with Navidrome, Gonic and Airsonic
 * through the documented 1.16.1 API only.
 *
 * Lossless asks for `format=raw`, which is the server's original file. The
 * lower levels ask the server to transcode with an explicit format and
 * bitrate cap; the app never claims those are lossless or upsamples them.
 */
class SubsonicMusicSource(
    private val config: SourceConfig,
    private val client: SubsonicClient,
) : MusicSource {

    override val id: String = config.id
    override val type: SourceType = SourceType.SUBSONIC
    override val displayName: String =
        config.displayName.ifBlank { config.serverUrl }
    override val capabilities: SourceCapabilities = SourceCapabilities(
        search = true,
        browse = true,
        stream = true,
        coverArt = true,
        starring = true,
        lossless = true,
        download = false,
        librarySync = false,
        playlistImport = false,
        maxBitrateKbps = 320,
    )

    @Volatile
    private var extensionsCache: Set<String>? = null

    override suspend fun health(): SourceHealth = when (val result = client.ping()) {
        is SourceResult.Success -> {
            val payload = result.value
            val server = listOfNotNull(payload.type, payload.serverVersion)
                .takeIf { it.isNotEmpty() }
                ?.joinToString(" ")
            val extensions = extensions().takeIf { it.isNotEmpty() }
                ?.sorted()
                ?.joinToString(", ")
            SourceHealth.Ok(
                listOfNotNull(
                    server,
                    extensions?.let { "OpenSubsonic: $it" },
                ).takeIf { it.isNotEmpty() }?.joinToString(" · "),
            )
        }
        is SourceResult.Failed -> when (val error = result.error) {
            is SourceError.Unauthorized ->
                SourceHealth.Rejected(error.detail ?: "Wrong username or password")
            is SourceError.Forbidden ->
                SourceHealth.Rejected(error.detail ?: "This account is not allowed")
            is SourceError.Certificate ->
                SourceHealth.Rejected(error.detail ?: "Certificate fingerprint changed")
            is SourceError.Timeout ->
                SourceHealth.Unreachable("Server timed out")
            is SourceError.Network ->
                SourceHealth.Unreachable(error.detail ?: "Server did not respond")
            else -> SourceHealth.Unreachable("Server error")
        }
        is SourceResult.Missing -> SourceHealth.Unreachable("Server did not answer")
    }

    /** OpenSubsonic extension names, e.g. apiKeyAuthentication; empty if none. */
    suspend fun extensions(): Set<String> = extensionsCache ?: run {
        val result = client.call("getOpenSubsonicExtensions")
        val names = (result as? SourceResult.Success)?.value
            ?.openSubsonicExtensions
            ?.map { it.name }
            ?.toSet()
            .orEmpty()
        extensionsCache = names
        names
    }

    override suspend fun search(
        query: String,
        limit: Int,
        cursor: String?,
    ): SourceResult<SearchPage> {
        if (query.isBlank()) return SourceResult.Success(SearchPage(emptyList()))
        val result = client.call(
            "search3",
            mapOf(
                "query" to query,
                "songCount" to limit.toString(),
                "songOffset" to (cursor ?: "0"),
                "artistCount" to "0",
                "albumCount" to "0",
            ),
        )
        return when (result) {
            is SourceResult.Success -> {
                val songs = result.value.searchResult?.songs.orEmpty()
                SourceResult.Success(SearchPage(songs.map { it.toTrack() }))
            }
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }
    }

    override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> = when (node.kind) {
        BrowseKind.ROOT -> SourceResult.Success(BrowsePage())
        BrowseKind.ARTISTS -> artists()
        BrowseKind.ARTIST -> artist(node.id)
        BrowseKind.ALBUMS -> albums()
        BrowseKind.ALBUM -> album(node.id)
        BrowseKind.PLAYLISTS -> playlists()
        BrowseKind.PLAYLIST -> playlist(node.id)
    }

    private suspend fun artists(): SourceResult<BrowsePage> =
        when (val result = client.call("getArtists")) {
            is SourceResult.Success -> {
                val artists = result.value.artists?.index.orEmpty()
                    .flatMap { it.artist }
                    .map { it.toArtist() }
                SourceResult.Success(BrowsePage(artists = artists))
            }
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }

    private suspend fun artist(artistId: String?): SourceResult<BrowsePage> {
        if (artistId.isNullOrBlank()) return SourceResult.Missing("artist")
        return when (val result = client.call("getArtist", mapOf("id" to artistId))) {
            is SourceResult.Success -> {
                val artist = result.value.artist
                SourceResult.Success(
                    BrowsePage(
                        title = artist?.name,
                        albums = artist?.album.orEmpty().map { it.toAlbum() },
                    ),
                )
            }
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }
    }

    private suspend fun albums(): SourceResult<BrowsePage> =
        when (
            val result = client.call(
                "getAlbumList2",
                mapOf("type" to "alphabeticalByArtist", "size" to "100", "offset" to "0"),
            )
        ) {
            is SourceResult.Success -> {
                val albums = result.value.albumList?.album.orEmpty().map { it.toAlbum() }
                SourceResult.Success(BrowsePage(albums = albums))
            }
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }

    private suspend fun album(albumId: String?): SourceResult<BrowsePage> {
        if (albumId.isNullOrBlank()) return SourceResult.Missing("album")
        return when (val result = client.call("getAlbum", mapOf("id" to albumId))) {
            is SourceResult.Success -> {
                val album = result.value.album
                SourceResult.Success(
                    BrowsePage(
                        title = album?.name,
                        tracks = album?.songs.orEmpty().map { it.toTrack() },
                    ),
                )
            }
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }
    }

    private suspend fun playlists(): SourceResult<BrowsePage> =
        when (val result = client.call("getPlaylists")) {
            is SourceResult.Success -> {
                val playlists = result.value.playlists?.playlist.orEmpty().map { it.toPlaylist() }
                SourceResult.Success(BrowsePage(playlists = playlists))
            }
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }

    private suspend fun playlist(playlistId: String?): SourceResult<BrowsePage> {
        if (playlistId.isNullOrBlank()) return SourceResult.Missing("playlist")
        return when (val result = client.call("getPlaylist", mapOf("id" to playlistId))) {
            is SourceResult.Success -> {
                val playlist = result.value.playlist
                SourceResult.Success(
                    BrowsePage(
                        title = playlist?.name,
                        tracks = playlist?.entries.orEmpty().map { it.toTrack() },
                    ),
                )
            }
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }
    }

    override suspend fun stream(track: Track, level: QualityLevel): SourceResult<StreamHandle> {
        if (track.id.isBlank()) return SourceResult.Missing("track")
        val transcode = level.transcode()
        val url = client.streamUrl(track.id, transcode.format, transcode.maxBitRate)
        val lossless = level == QualityLevel.LOSSLESS
        return SourceResult.Success(
            StreamHandle(
                url = url,
                mimeType = if (lossless) track.mimeType else "audio/mpeg",
                codec = if (lossless) track.mimeType.audioCodec() else "mp3",
                bitrateKbps = transcode.maxBitRate,
                sampleRateHz = null,
                bitDepth = null,
                lossless = lossless,
                transcoded = !lossless,
                durationMs = track.durationMs.takeIf { it > 0 },
                sourceName = displayName,
            ),
        )
    }

    override suspend fun coverArt(coverArtId: String, sizePx: Int?): SourceResult<ByteArray> =
        if (coverArtId.isBlank()) {
            SourceResult.Missing("artwork")
        } else {
            client.coverArt(coverArtId, sizePx)
        }

    override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> {
        if (trackId.isBlank()) return SourceResult.Missing("track")
        val result = client.call(
            if (starred) "star" else "unstar",
            mapOf("id" to trackId),
        )
        return when (result) {
            is SourceResult.Success -> SourceResult.Success(Unit)
            is SourceResult.Failed -> result
            is SourceResult.Missing -> result
        }
    }

    private fun Child.toTrack(): Track = Track(
        id = id,
        title = title ?: name ?: "",
        artist = artist.orEmpty(),
        album = album,
        albumId = albumId,
        durationMs = (duration ?: 0) * 1_000L,
        artworkUri = coverArt?.let { SourceArtwork.uri(sourceId = this@SubsonicMusicSource.id, artworkId = it) },
        mimeType = contentType ?: suffix.toMimeType(),
        sourceId = this@SubsonicMusicSource.id,
    )

    private fun ArtistRef.toArtist(): Artist = Artist(
        id = id,
        name = name,
        artworkUri = coverArt?.let { SourceArtwork.uri(sourceId = this@SubsonicMusicSource.id, artworkId = it) },
        trackCount = albumCount ?: 0,
    )

    private fun AlbumRef.toAlbum(): Album = Album(
        id = id,
        title = name,
        artist = artist.orEmpty(),
        artworkUri = coverArt?.let { SourceArtwork.uri(sourceId = this@SubsonicMusicSource.id, artworkId = it) },
        trackCount = songCount ?: 0,
    )

    private fun PlaylistRef.toPlaylist(): SourcePlaylist = SourcePlaylist(
        id = id,
        name = name,
        trackCount = songCount ?: 0,
        artworkUri = coverArt?.let { SourceArtwork.uri(sourceId = this@SubsonicMusicSource.id, artworkId = it) },
    )

    private data class Transcode(val format: String, val maxBitRate: Int?)

    private fun QualityLevel.transcode(): Transcode = when (this) {
        QualityLevel.LOSSLESS -> Transcode(format = "raw", maxBitRate = null)
        QualityLevel.HIGH -> Transcode(format = "mp3", maxBitRate = 320)
        QualityLevel.MEDIUM -> Transcode(format = "mp3", maxBitRate = 192)
        QualityLevel.LOW -> Transcode(format = "mp3", maxBitRate = 128)
    }

    private fun String?.toMimeType(): String? = when (this?.lowercase()) {
        "flac" -> "audio/flac"
        "mp3" -> "audio/mpeg"
        "aac", "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "wav" -> "audio/wav"
        "alac" -> "audio/alac"
        "wma" -> "audio/x-ms-wma"
        else -> null
    }

    private fun String?.audioCodec(): String? = when (this?.lowercase()) {
        "audio/flac" -> "flac"
        "audio/mpeg" -> "mp3"
        "audio/mp4" -> "aac"
        "audio/ogg" -> "vorbis"
        "audio/opus" -> "opus"
        "audio/wav" -> "pcm"
        "audio/alac" -> "alac"
        else -> this
    }
}
