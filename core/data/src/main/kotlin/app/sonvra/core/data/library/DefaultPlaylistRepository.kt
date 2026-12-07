package app.sonvra.core.data.library

import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.ImportedPlaylist
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.PlaylistRemoteInfo
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.ResyncMode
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
                    remote = summary.remote(),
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
                    remote = it.remote(),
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
        val playlistId = playlistDao.playlistIdOfEntry(entryId) ?: return@withLock
        playlistDao.deleteEntry(entryId)
        playlistDao.touch(playlistId, System.currentTimeMillis())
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

    override suspend fun createImported(
        name: String,
        remote: PlaylistRemoteInfo,
        tracks: List<Track>,
    ): ImportedPlaylist = writeMutex.withLock {
        val now = System.currentTimeMillis()
        val unique = uniqueName(name, excludeId = 0L)
        val id = playlistDao.insertPlaylist(
            PlaylistEntity(
                name = unique,
                nameKey = unique.key(),
                createdAtMs = now,
                updatedAtMs = now,
                remoteSource = remote.source,
                remotePlaylistId = remote.remotePlaylistId,
                lastSyncedAtMs = remote.lastSyncedAtMs.takeIf { it > 0L } ?: now,
            ),
        )
        val resolved = dedupe(tracks)
        playlistDao.insertEntries(
            resolved.mapIndexed { index, track -> track.toEntry(id, index, now) },
        )
        ImportedPlaylist(
            localPlaylistId = id,
            added = resolved.size,
            skipped = tracks.size - resolved.size,
        )
    }

    override fun remoteInfo(playlistId: Long): Flow<PlaylistRemoteInfo?> =
        playlistDao.observeSummary(playlistId).map { row ->
            val source = row?.remoteSource ?: return@map null
            val remoteId = row.remotePlaylistId ?: return@map null
            PlaylistRemoteInfo(source, remoteId, row.lastSyncedAtMs)
        }

    override suspend fun resync(
        playlistId: Long,
        remote: PlaylistRemoteInfo,
        tracks: List<Track>,
        mode: ResyncMode,
    ): ImportedPlaylist = writeMutex.withLock {
        val existing = playlistDao.playlistById(playlistId)
            ?: return@withLock ImportedPlaylist(playlistId, 0, tracks.size)
        val now = System.currentTimeMillis()
        val syncedAt = remote.lastSyncedAtMs.takeIf { it > 0L } ?: now
        val existingEntries = playlistDao.entriesOnce(playlistId)
        val existingByKey = existingEntries.associateBy { keyOf(it.sourceId, it.sourceTrackId) }
        val resolved = dedupe(tracks)
        val duplicateCount = tracks.size - resolved.size

        if (mode == ResyncMode.KEEP_MINE) {
            var position = existingEntries.maxOfOrNull { it.position } ?: -1
            val appended = resolved.filter { keyOf(it.sourceId, it.id) !in existingByKey }
            playlistDao.insertEntries(
                appended.map { track ->
                    position += 1
                    track.toEntry(playlistId, position, now)
                },
            )
            playlistDao.setRemote(playlistId, remote.source, remote.remotePlaylistId, syncedAt)
            playlistDao.touch(playlistId, now)
            return@withLock ImportedPlaylist(
                localPlaylistId = playlistId,
                added = appended.size,
                skipped = duplicateCount,
                alreadyPresent = resolved.size - appended.size,
                removed = 0,
            )
        }

        val remoteKeys = resolved.map { keyOf(it.sourceId, it.id) }.toSet()
        playlistDao.replaceEntries(
            playlistId = playlistId,
            entries = resolved.mapIndexed { index, track ->
                track.toEntry(
                    playlistId = playlistId,
                    position = index,
                    addedAtMs = existingByKey[keyOf(track.sourceId, track.id)]?.addedAtMs ?: now,
                )
            },
        )
        playlistDao.setRemote(playlistId, remote.source, remote.remotePlaylistId, syncedAt)
        playlistDao.touch(playlistId, now)
        ImportedPlaylist(
            localPlaylistId = existing.id,
            added = resolved.count { keyOf(it.sourceId, it.id) !in existingByKey },
            skipped = duplicateCount,
            alreadyPresent = resolved.count { keyOf(it.sourceId, it.id) in existingByKey },
            removed = existingEntries.count { keyOf(it.sourceId, it.sourceTrackId) !in remoteKeys },
        )
    }

    private fun dedupe(tracks: List<Track>): List<Track> {
        val seen = mutableSetOf<String>()
        return tracks.filter { seen.add(keyOf(it.sourceId, it.id)) }
    }

    private fun keyOf(sourceId: String, trackId: String): String = "$sourceId\u0000$trackId"

    private fun Track.toEntry(
        playlistId: Long,
        position: Int,
        addedAtMs: Long,
    ): PlaylistTrackEntity = PlaylistTrackEntity(
        playlistId = playlistId,
        sourceId = sourceId.ifBlank { LOCAL_SOURCE_ID },
        sourceTrackId = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        artworkUri = artworkUri,
        mimeType = mimeType,
        position = position,
        addedAtMs = addedAtMs,
    )

    private fun PlaylistSummaryRow.remote(): PlaylistRemoteInfo? {
        val source = remoteSource ?: return null
        val remoteId = remotePlaylistId ?: return null
        return PlaylistRemoteInfo(source, remoteId, lastSyncedAtMs)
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
