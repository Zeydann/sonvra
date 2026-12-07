package app.sonvra.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.account.google.YouTubeAccountRepository
import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.ResyncMode
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.Track
import app.sonvra.imports.PlaylistImportDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistDetailUiState(
    val playlist: Playlist? = null,
    val tracks: List<PlaylistTrack> = emptyList(),
    val resync: ResyncState = ResyncState.Idle,
)

/** One-way update from the remote service, shown inline on the detail screen. */
sealed interface ResyncState {
    data object Idle : ResyncState
    data object Running : ResyncState
    data class Done(val added: Int, val removed: Int) : ResyncState
    data object Failed : ResyncState
}

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val repository: PlaylistRepository,
    private val importers: PlaylistImportDispatcher,
    accounts: YouTubeAccountRepository,
) : ViewModel() {

    private val _resync = MutableStateFlow<ResyncState>(ResyncState.Idle)
    private var resyncTarget: Long? = null
    private var resyncJob: Job? = null

    init {
        viewModelScope.launch {
            accounts.signOuts.collect {
                resyncJob?.cancel()
                _resync.value = ResyncState.Idle
            }
        }
    }

    val playlists: StateFlow<List<Playlist>> = repository.playlists().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _recentlyDeleted = MutableStateFlow<DeletedPlaylist?>(null)
    val recentlyDeleted: StateFlow<DeletedPlaylist?> = _recentlyDeleted.asStateFlow()

    fun detail(id: Long): Flow<PlaylistDetailUiState> {
        if (resyncTarget != id) {
            resyncTarget = id
            _resync.value = ResyncState.Idle
        }
        return combine(repository.playlist(id), repository.tracks(id), _resync) {
                playlist,
                tracks,
                resync,
            ->
            PlaylistDetailUiState(playlist = playlist, tracks = tracks, resync = resync)
        }
    }

    fun create(name: String) {
        viewModelScope.launch { repository.create(name) }
    }

    fun rename(id: Long, name: String) {
        viewModelScope.launch { repository.rename(id, name) }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            val deleted = repository.delete(id)
            if (deleted != null) _recentlyDeleted.value = deleted
        }
    }

    fun undoDelete() {
        val deleted = _recentlyDeleted.value ?: return
        _recentlyDeleted.value = null
        viewModelScope.launch { repository.restore(deleted) }
    }

    fun dismissUndo() {
        _recentlyDeleted.value = null
    }

    suspend fun addTracks(playlistId: Long, tracks: List<Track>): PlaylistAddResult =
        repository.addTracks(playlistId, tracks)

    suspend fun createAndAdd(name: String, tracks: List<Track>): PlaylistAddResult {
        val id = repository.create(name)
        return repository.addTracks(id, tracks)
    }

    fun removeEntry(entryId: Long) {
        viewModelScope.launch { repository.removeEntry(entryId) }
    }

    fun moveEntry(playlistId: Long, from: Int, to: Int) {
        viewModelScope.launch { repository.moveEntry(playlistId, from, to) }
    }

    /**
     * Re-reads the remote playlist and writes it back through the importer.
     * [remoteSource] is the stored [app.sonvra.core.domain.PlaylistRemoteInfo.source]
     * so the right implementation handles it.
     */
    fun resync(playlistId: Long, remoteSource: String, remotePlaylistId: String, mode: ResyncMode) {
        val kind = runCatching { ImportSource.valueOf(remoteSource) }.getOrNull() ?: return
        val importer = importers.importer(kind) ?: return
        _resync.value = ResyncState.Running
        resyncJob = viewModelScope.launch {
            val reviewed = importer.review(remotePlaylistId)
            _resync.value = when (reviewed) {
                is SourceResult.Success -> when (
                    val result = importer.resync(reviewed.value, playlistId, mode)
                ) {
                    is SourceResult.Success -> ResyncState.Done(
                        added = result.value.added,
                        removed = result.value.removed,
                    )
                    is SourceResult.Missing -> ResyncState.Failed
                    is SourceResult.Failed -> ResyncState.Failed
                }
                is SourceResult.Missing -> ResyncState.Failed
                is SourceResult.Failed -> ResyncState.Failed
            }
        }
    }

    fun dismissResync() {
        _resync.value = ResyncState.Idle
    }
}
