package app.sonvra.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.HomeFeed
import app.sonvra.core.domain.HomeFeedRepository
import app.sonvra.core.domain.SourceAlbumDetail
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.YouTubeWebSessionController
import app.sonvra.core.domain.YouTubeWebSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: HomeFeedRepository,
    webSession: Optional<YouTubeWebSessionController>,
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

    init {
        webSession.orElse(null)?.let { controller ->
            viewModelScope.launch {
                controller.state
                    .map { it is YouTubeWebSessionState.SignedIn }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { signedIn ->
                        if (signedIn) startRefresh(force = false)
                    }
            }
        }
    }

    fun refresh() = startRefresh(force = true)

    /** Refreshes only when the cache is stale; called whenever Home becomes visible. */
    fun onShown() = startRefresh(force = false)

    private fun startRefresh(force: Boolean) {
        // Claim the slot before launching so a pull and an ON_RESUME cannot both
        // start a refresh in the same frame. A second trigger joins the first.
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            try {
                repository.refresh(force = force)
            } finally {
                refreshing.value = false
            }
        }
    }

    suspend fun albumDetail(sourceId: String, albumId: String): SourceResult<SourceAlbumDetail> =
        repository.albumDetail(sourceId, albumId)
}
