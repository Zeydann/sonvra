package app.sonvra.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.HomeFeed
import app.sonvra.core.domain.HomeFeedRepository
import app.sonvra.core.domain.SourceAlbumDetail
import app.sonvra.core.domain.SourceResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: HomeFeedRepository,
) : ViewModel() {

    val feed: StateFlow<HomeFeed> = repository.feed().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeFeed(),
    )

    val refreshFailed: StateFlow<Boolean> = repository.refreshFailed.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false,
    )

    private val refreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = refreshing

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                repository.refresh(force = true)
            } finally {
                refreshing.value = false
            }
        }
    }

    /** Refreshes only when the cache is stale; called whenever Home becomes visible. */
    fun onShown() {
        if (refreshing.value) return
        viewModelScope.launch { runCatching { repository.refresh(force = false) } }
    }

    suspend fun albumDetail(sourceId: String, albumId: String): SourceResult<SourceAlbumDetail> =
        repository.albumDetail(sourceId, albumId)
}
