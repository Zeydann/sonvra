package app.sonvra.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.HomeFeedRepository
import app.sonvra.core.domain.SourceAlbum
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class RemoteAlbumUiState(
    val loading: Boolean = true,
    val album: SourceAlbum? = null,
    val tracks: List<Track> = emptyList(),
    val failed: Boolean = false,
)

@HiltViewModel
class RemoteAlbumViewModel @Inject constructor(
    private val repository: HomeFeedRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(RemoteAlbumUiState())
    val state: StateFlow<RemoteAlbumUiState> = _state

    fun load(sourceId: String, albumId: String) {
        viewModelScope.launch {
            _state.value = RemoteAlbumUiState(loading = true)
            when (val result = repository.albumDetail(sourceId, albumId)) {
                is SourceResult.Success -> _state.value = RemoteAlbumUiState(
                    loading = false,
                    album = result.value.album,
                    tracks = result.value.tracks,
                )

                else -> _state.value = RemoteAlbumUiState(loading = false, failed = true)
            }
        }
    }
}
