package app.sonvra.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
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
)

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val repository: PlaylistRepository,
) : ViewModel() {

    val playlists: StateFlow<List<Playlist>> = repository.playlists().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _recentlyDeleted = MutableStateFlow<DeletedPlaylist?>(null)
    val recentlyDeleted: StateFlow<DeletedPlaylist?> = _recentlyDeleted.asStateFlow()

    fun detail(id: Long): Flow<PlaylistDetailUiState> =
        combine(repository.playlist(id), repository.tracks(id)) { playlist, tracks ->
            PlaylistDetailUiState(playlist = playlist, tracks = tracks)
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
}
