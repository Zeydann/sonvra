package app.sonvra.source.subsonic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Subsonic API 1.16.1 responses, JSON flavour (`f=json`). Only the fields the
 * client reads are declared; `ignoreUnknownKeys` keeps OpenSubsonic additions
 * from breaking a parse.
 */
@Serializable
internal data class SubsonicEnvelope(
    @SerialName("subsonic-response") val response: SubsonicResponse,
)

@Serializable
internal data class SubsonicResponse(
    val status: String = "",
    val version: String? = null,
    val type: String? = null,
    val serverVersion: String? = null,
    val openSubsonic: Boolean? = null,
    val error: SubsonicError? = null,
    val artists: Artists? = null,
    val artist: ArtistDetail? = null,
    val album: AlbumDetail? = null,
    @SerialName("albumList2") val albumList: AlbumList? = null,
    @SerialName("searchResult3") val searchResult: SearchResult? = null,
    val playlists: Playlists? = null,
    val playlist: PlaylistDetail? = null,
    val openSubsonicExtensions: List<Extension>? = null,
) {
    val ok: Boolean get() = status == "ok"
}

@Serializable
internal data class SubsonicError(
    val code: Int = 0,
    val message: String? = null,
)

@Serializable
internal data class Extension(
    val name: String = "",
    val versions: List<Int> = emptyList(),
)

@Serializable
internal data class Artists(
    val index: List<ArtistIndex> = emptyList(),
)

@Serializable
internal data class ArtistIndex(
    val name: String? = null,
    val artist: List<ArtistRef> = emptyList(),
)

@Serializable
internal data class ArtistRef(
    val id: String = "",
    val name: String = "",
    val coverArt: String? = null,
    val albumCount: Int? = null,
)

@Serializable
internal data class ArtistDetail(
    val id: String = "",
    val name: String = "",
    val coverArt: String? = null,
    val album: List<AlbumRef> = emptyList(),
)

@Serializable
internal data class AlbumRef(
    val id: String = "",
    val name: String = "",
    val artist: String? = null,
    val coverArt: String? = null,
    val songCount: Int? = null,
    val duration: Int? = null,
)

@Serializable
internal data class AlbumDetail(
    val id: String = "",
    val name: String = "",
    val artist: String? = null,
    val coverArt: String? = null,
    @SerialName("song") val songs: List<Child> = emptyList(),
)

@Serializable
internal data class AlbumList(
    val album: List<AlbumRef> = emptyList(),
)

@Serializable
internal data class SearchResult(
    val artist: List<ArtistRef> = emptyList(),
    val album: List<AlbumRef> = emptyList(),
    @SerialName("song") val songs: List<Child> = emptyList(),
)

@Serializable
internal data class Playlists(
    val playlist: List<PlaylistRef> = emptyList(),
)

@Serializable
internal data class PlaylistRef(
    val id: String = "",
    val name: String = "",
    val songCount: Int? = null,
    val coverArt: String? = null,
)

@Serializable
internal data class PlaylistDetail(
    val id: String = "",
    val name: String = "",
    @SerialName("entry") val entries: List<Child> = emptyList(),
)

@Serializable
internal data class Child(
    val id: String = "",
    val title: String? = null,
    val name: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val coverArt: String? = null,
    val contentType: String? = null,
    val suffix: String? = null,
    val duration: Int? = null,
    val bitRate: Int? = null,
    val samplingRate: Int? = null,
    val bitDepth: Int? = null,
    val track: Int? = null,
)
