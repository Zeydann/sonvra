package app.sonvra.core.data.library

import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.Track
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class DefaultPlaylistRepository @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val libraryDao: LibraryDao,
) : PlaylistRepository {

    private val writeMutex = Mutex()

    override fun playlists(): Flow<List<Playlist>> =
        combine(
            playlistDao.observeSummaries(),
            playlistDao.observeArtworks(),
        ) { summaries, artworks ->
            val covers = artworks.groupBy { it.playlistId }
                .mapValues { (_, rows) ->
                    rows.map { it.artworkUri }.distinct().take(4)
                }
            summaries.map { summary ->
                Playlist(
                    id = summary.id,
                    name = summary.name,
                    trackCount = summary.trackCount,
                    totalDurationMs = summary.totalDurationMs,
                    coverArtworkUris = covers[summary.id].orEmpty(),
                    updatedAtMs = summary.updatedAtMs,
                )
            }
        }

    override fun playlist(id: Long): Flow<Playlist?> =
        combine(
            playlistDao.observeSummary(id),
            playlistDao.observeArtworks(),
        ) { summary, artworks ->
            summary?.let {
                Playlist(
                    id = it.id,
                    name = it.name,
                    trackCount = it.trackCount,
                    totalDurationMs = it.totalDurationMs,
                    coverArtworkUris = artworks
                        .asSequence()
                        .filter { row -> row.playlistId == id }
                        .map { row -> row.artworkUri }
                        .distinct()
                        .take(4)
                        .toList(),
                    updatedAtMs = it.updatedAtMs,
                )
            }
        }

    override fun tracks(playlistId: Long): Flow<List<PlaylistTrack>> =
        combine(
            playlistDao.observeEntries(playlistId),
            libraryDao.observeTracksWithStats(),
        ) { entries, library ->
            val live = library.associateBy { it.track.id }
            entries.map { entry ->
                entry.toDomain(
                    if (entry.sourceId == LOCAL_SOURCE_ID) live[entry.sourceTrackId]?.toDomain()
                    else null,
                )
            }
        }

    override suspend fun create(name: String): Long = writeMutex.withLock {
        val now = System.currentTimeMillis()
        val unique = uniqueName(name, excludeId = 0L)
        playlistDao.insertPlaylist(
            PlaylistEntity(
                name = unique,
                nameKey = unique.key(),
                createdAtMs = now,
                updatedAtMs = now,
            ),
        )
    }

    override suspend fun rename(id: Long, name: String) = writeMutex.withLock {
        val existing = playlistDao.playlistById(id) ?: return@withLock
        val unique = uniqueName(name, excludeId = id)
        playlistDao.updatePlaylist(
            existing.copy(
                name = unique,
                nameKey = unique.key(),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun delete(id: Long): DeletedPlaylist? = writeMutex.withLock {
        val existing = playlistDao.playlistById(id) ?: return@withLock null
        val entries = playlistDao.entriesOnce(id)
        playlistDao.deletePlaylist(id)
        DeletedPlaylist(
            name = existing.name,
            entries = entries.map { it.toDomain(libraryTrack = null) },
        )
    }

    override suspend fun restore(deleted: DeletedPlaylist): Long = writeMutex.withLock {
        val now = System.currentTimeMillis()
        val unique = uniqueName(deleted.name, excludeId = 0L)
        val id = playlistDao.insertPlaylist(
            PlaylistEntity(
                name = unique,
                nameKey = unique.key(),
                createdAtMs = now,
                updatedAtMs = now,
            ),
        )
        playlistDao.insertEntries(
            deleted.entries.map { row ->
                PlaylistTrackEntity(
                    playlistId = id,
                    sourceId = row.track.sourceId,
                    sourceTrackId = row.track.id,
                    title = row.track.title,
                    artist = row.track.artist,
                    album = row.track.album,
                    durationMs = row.track.durationMs,
                    artworkUri = row.track.artworkUri,
                    mimeType = row.track.mimeType,
                    position = row.position,
                    addedAtMs = now,
                )
            },
        )
        id
    }

    override suspend fun addTracks(
        playlistId: Long,
        tracks: List<Track>,
    ): PlaylistAddResult = writeMutex.withLock {
        if (playlistDao.playlistById(playlistId) == null) return@withLock PlaylistAddResult.ALREADY_PRESENT
        val now = System.currentTimeMillis()
        var position = playlistDao.maxPosition(playlistId)
        val seen = mutableSetOf<String>()
        val entries = tracks.mapNotNull { track ->
            val key = "${track.sourceId}\u0000${track.id}"
            if (!seen.add(key)) return@mapNotNull null
            if (playlistDao.contains(playlistId, track.sourceId, track.id)) return@mapNotNull null
            position += 1
            PlaylistTrackEntity(
                playlistId = playlistId,
                sourceId = track.sourceId.ifBlank { LOCAL_SOURCE_ID },
                sourceTrackId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                artworkUri = track.artworkUri,
                mimeType = track.mimeType,
                position = position,
                addedAtMs = now,
            )
        }
        if (entries.isEmpty()) return@withLock PlaylistAddResult.ALREADY_PRESENT
        playlistDao.insertEntries(entries)
        playlistDao.touch(playlistId, now)
        PlaylistAddResult.ADDED
    }

    override suspend fun removeEntry(entryId: Long) = writeMutex.withLock {
        playlistDao.deleteEntry(entryId)
    }

    override suspend fun moveEntry(playlistId: Long, from: Int, to: Int) = writeMutex.withLock {
        val entries = playlistDao.entriesOnce(playlistId).toMutableList()
        if (from == to || from !in entries.indices || to !in entries.indices) return@withLock
        val moved = entries.removeAt(from)
        entries.add(to, moved)
        entries.forEachIndexed { index, entry ->
            if (entry.position != index) playlistDao.updateEntryPosition(entry.id, index)
        }
        playlistDao.touch(playlistId, System.currentTimeMillis())
    }

    private suspend fun uniqueName(raw: String, excludeId: Long): String {
        val base = raw.trim().ifBlank { "Playlist" }.take(MAX_NAME_LENGTH)
        var candidate = base
        var suffix = 2
        while (playlistDao.findByKey(candidate.key(), excludeId) != null) {
            val tail = " ($suffix)"
            candidate = base.take(MAX_NAME_LENGTH - tail.length) + tail
            suffix += 1
        }
        return candidate
    }

    private fun String.key(): String = trim().lowercase(Locale.ROOT)

    private companion object {
        const val MAX_NAME_LENGTH = 80
    }
}
