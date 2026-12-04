package app.sonvra.ui.player

import app.sonvra.core.domain.LyricLine

/** Everything the Now Playing lyrics panel can render. */
sealed interface LyricsUiState {

    /** No lookup has been requested yet. */
    data object Idle : LyricsUiState

    data object Loading : LyricsUiState

    /** Timed lines, already sorted by the parser. */
    data class Synced(val lines: List<LyricLine>) : LyricsUiState

    data class Plain(val text: String) : LyricsUiState

    data object Instrumental : LyricsUiState

    data object NotFound : LyricsUiState

    /** The user disabled online lookup and nothing was cached. */
    data object Disabled : LyricsUiState

    data class Error(val message: String) : LyricsUiState
}
