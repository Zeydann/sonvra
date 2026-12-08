package app.sonvra.core.data.home

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.sonvra.core.domain.HomeAlbum
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Remote Home shelves are cached as one row per shelf. Local shelves are never
 * cached here: Room already holds the library, and recomputing them is cheap.
 */
@Entity(tableName = "home_cache")
data class HomeCacheEntity(
    @PrimaryKey val id: String,
    val type: String,
    val artistName: String?,
    val payloadJson: String,
    val fetchedAtMs: Long,
    val position: Int,
    val authenticated: Boolean = false,
)

@Dao
interface HomeCacheDao {

    @Query("SELECT * FROM home_cache ORDER BY position")
    fun observeAll(): Flow<List<HomeCacheEntity>>

    @Query("SELECT * FROM home_cache WHERE authenticated = :authenticated ORDER BY position")
    fun observeByAuthenticated(authenticated: Boolean): Flow<List<HomeCacheEntity>>

    @Query("SELECT * FROM home_cache ORDER BY position")
    suspend fun all(): List<HomeCacheEntity>

    @Query("SELECT * FROM home_cache WHERE authenticated = :authenticated ORDER BY position")
    suspend fun allByAuthenticated(authenticated: Boolean): List<HomeCacheEntity>

    @Upsert
    suspend fun upsertAll(rows: List<HomeCacheEntity>)

    @Query("DELETE FROM home_cache")
    suspend fun clear()

    @Query("DELETE FROM home_cache WHERE authenticated = :authenticated")
    suspend fun deleteByAuthenticated(authenticated: Boolean)

    @Query("DELETE FROM home_cache WHERE type = :type")
    suspend fun deleteByType(type: String)

    @Query("DELETE FROM home_cache WHERE type = :type AND authenticated = :authenticated")
    suspend fun deleteByTypeAndAuthenticated(type: String, authenticated: Boolean)

    @Query("SELECT MAX(fetchedAtMs) FROM home_cache")
    suspend fun newestAtMs(): Long?

    @Query("SELECT MAX(fetchedAtMs) FROM home_cache WHERE authenticated = :authenticated")
    suspend fun newestAtMs(authenticated: Boolean): Long?
}

@Serializable
internal data class CachedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val mimeType: String? = null,
    val sourceId: String = "",
    val groupLabel: String? = null,
)

@Serializable
internal data class CachedAlbum(
    val id: String,
    val sourceId: String,
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val releaseType: String? = null,
    val trackCount: Int = 0,
)

@Serializable
internal data class HomePayload(
    val title: String? = null,
    val tracks: List<CachedTrack> = emptyList(),
    val albums: List<CachedAlbum> = emptyList(),
)

internal object HomeCacheCodec {

    val json = Json { ignoreUnknownKeys = true }

    fun encode(section: HomeSection): String = json.encodeToString(
        HomePayload.serializer(),
        HomePayload(
            title = section.title,
            tracks = section.tracks.map { it.toCached() },
            albums = section.albums.map { it.toCached() },
        ),
    )

    fun decode(entity: HomeCacheEntity): HomeSection {
        val payload = runCatching {
            json.decodeFromString(HomePayload.serializer(), entity.payloadJson)
        }.getOrDefault(HomePayload())
        val type = runCatching { HomeSectionType.valueOf(entity.type) }
            .getOrDefault(HomeSectionType.RECENTS)
        return HomeSection(
            id = entity.id,
            type = type,
            title = payload.title,
            tracks = payload.tracks.map { it.toDomain() },
            albums = payload.albums.map { it.toDomain() },
            artistName = entity.artistName,
            isRemote = true,
            isAuthenticated = entity.authenticated,
        )
    }

    fun row(
        section: HomeSection,
        fetchedAtMs: Long,
        position: Int = section.type.ordinal,
    ): HomeCacheEntity = HomeCacheEntity(
        id = section.id,
        type = section.type.name,
        artistName = section.artistName,
        payloadJson = encode(section),
        fetchedAtMs = fetchedAtMs,
        position = position,
        authenticated = section.isAuthenticated,
    )

    private fun HomeTrack.toCached() = CachedTrack(
        id = track.id,
        title = track.title,
        artist = track.artist,
        album = track.album,
        albumId = track.albumId,
        durationMs = track.durationMs,
        artworkUri = track.artworkUri,
        mimeType = track.mimeType,
        sourceId = track.sourceId,
        groupLabel = groupLabel,
    )

    private fun CachedTrack.toDomain() = HomeTrack(
        track = Track(
            id = id,
            title = title,
            artist = artist,
            album = album,
            albumId = albumId,
            durationMs = durationMs,
            artworkUri = artworkUri,
            mimeType = mimeType,
            sourceId = sourceId,
        ),
        groupLabel = groupLabel,
    )

    private fun HomeAlbum.toCached() = CachedAlbum(
        id = id,
        sourceId = sourceId,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        releaseType = releaseType,
        trackCount = trackCount,
    )

    private fun CachedAlbum.toDomain() = HomeAlbum(
        id = id,
        sourceId = sourceId,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        releaseType = releaseType,
        trackCount = trackCount,
    )
}
