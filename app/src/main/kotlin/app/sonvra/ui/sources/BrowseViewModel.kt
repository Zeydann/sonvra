package app.sonvra.ui.sources

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.BrowseKind
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BrowseUiState(
    val loading: Boolean = true,
    val error: SourceError? = null,
    val page: BrowsePage = BrowsePage(),
)

@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val repository: MusicRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val sourceId: String = savedStateHandle["sourceId"] ?: ""
    val kindName: String = savedStateHandle["kind"] ?: BrowseKind.ARTISTS.name
    private val nodeId: String? = savedStateHandle["id"]

    private val _state = MutableStateFlow(BrowseUiState())
    val state: StateFlow<BrowseUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        val kind = runCatching { BrowseKind.valueOf(kindName) }
            .getOrDefault(BrowseKind.ARTISTS)
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            when (val result = repository.browse(sourceId, BrowseNode(kind, nodeId))) {
                is SourceResult.Success -> _state.value = BrowseUiState(
                    loading = false,
                    page = result.value,
                )
                is SourceResult.Failed -> _state.value = BrowseUiState(
                    loading = false,
                    error = result.error,
                )
                is SourceResult.Missing -> _state.value = BrowseUiState(
                    loading = false,
                    error = SourceError.Unavailable("Item not found"),
                )
            }
        }
    }
}
