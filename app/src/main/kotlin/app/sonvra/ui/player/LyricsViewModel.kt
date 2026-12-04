package app.sonvra.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.Lyrics
import app.sonvra.core.domain.LyricsRepository
import app.sonvra.core.domain.LyricsResult
import app.sonvra.core.domain.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the lyrics lookup for the Now Playing panel. The lookup is only
 * requested while the panel is visible; the result survives rotation because
 * the view model is scoped to the activity.
 */
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val lyricsRepository: LyricsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val state: StateFlow<LyricsUiState> = _state.asStateFlow()

    private var loadedKey: String? = null
    private var job: Job? = null

    fun load(track: Track, forceRefresh: Boolean = false) {
        val key = track.sourceId + ":" + track.id
        if (!forceRefresh && key == loadedKey) return

        loadedKey = key
        job?.cancel()
        _state.value = LyricsUiState.Loading
        job = viewModelScope.launch {
            _state.value = lyricsRepository.load(track, forceRefresh).toUiState()
        }
    }

    /** Drops the rendered lyrics after the cache was cleared. */
    fun reset() {
        job?.cancel()
        loadedKey = null
        _state.value = LyricsUiState.Idle
    }

    private fun LyricsResult.toUiState(): LyricsUiState = when (this) {
        is LyricsResult.Success -> lyrics.toUiState()
        LyricsResult.NotFound -> LyricsUiState.NotFound
        LyricsResult.Disabled -> LyricsUiState.Disabled
        is LyricsResult.Failure -> LyricsUiState.Error(message)
    }

    private fun Lyrics.toUiState(): LyricsUiState = when {
        lines.isNotEmpty() -> LyricsUiState.Synced(lines)
        instrumental -> LyricsUiState.Instrumental
        !plainText.isNullOrBlank() -> LyricsUiState.Plain(plainText.orEmpty())
        else -> LyricsUiState.NotFound
    }
}
