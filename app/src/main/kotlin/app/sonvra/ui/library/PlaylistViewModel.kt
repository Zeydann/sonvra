package app.sonvra.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.account.google.YouTubeAccountRepository
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.ResyncMode
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.Track
import app.sonvra.core.domain.YouTubeWebSessionController
import app.sonvra.core.domain.YouTubeWebSessionState
import app.sonvra.imports.PlaylistImportDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaylistDetailUiState(
    val playlist: Playlist? = null,
    val tracks: List<PlaylistTrack> = emptyList(),
    val resync: ResyncState = ResyncState.Idle,
)

data class YouTubeMusicPlaylistsUiState(
    val sessionState: YouTubeWebSessionState = YouTubeWebSessionState.SignedOut,
    val ytMusicEnabled: Boolean = true,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val playlists: List<RemotePlaylistSummary> = emptyList(),
    val error: SourceError? = null,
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
    webSessionController: Optional<YouTubeWebSessionController>,
    settings: SettingsRepository,
) : ViewModel() {

    private val webSessions: YouTubeWebSessionController? = webSessionController.orElse(null)
    private val _resync = MutableStateFlow<ResyncState>(ResyncState.Idle)
    private var resyncTarget: Long? = null
    private var resyncJob: Job? = null

    private data class RemoteFetchState(
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val playlists: List<RemotePlaylistSummary> = emptyList(),
        val error: SourceError? = null,
    )

    private val _ytFetch = MutableStateFlow(RemoteFetchState())
    private var ytFetchJob: Job? = null

    val ytMusicPlaylists: StateFlow<YouTubeMusicPlaylistsUiState> = combine(
        webSessions?.state ?: flowOf(YouTubeWebSessionState.SignedOut),
        settings.settings,
        _ytFetch,
    ) { session, appSettings, fetch ->
        val signedIn = session is YouTubeWebSessionState.SignedIn
        YouTubeMusicPlaylistsUiState(
            sessionState = session,
            ytMusicEnabled = appSettings.ytMusicEnabled,
            loading = signedIn && appSettings.ytMusicEnabled && fetch.loading,
            loaded = signedIn && appSettings.ytMusicEnabled && fetch.loaded,
            playlists = if (signedIn && appSettings.ytMusicEnabled) fetch.playlists else emptyList(),
            error = if (signedIn && appSettings.ytMusicEnabled) fetch.error else null,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = YouTubeMusicPlaylistsUiState(),
    )

    init {
        viewModelScope.launch {
            accounts.signOuts.collect {
                resyncJob?.cancel()
                _resync.value = ResyncState.Idle
            }
        }
        webSessions?.let { controller ->
            viewModelScope.launch {
                controller.state.collect { state ->
                    if (state !is YouTubeWebSessionState.SignedIn) {
                        ytFetchJob?.cancel()
                        _ytFetch.value = RemoteFetchState()
                    }
                }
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

    /**
     * Polite on-demand fetch of the signed-in user's YouTube Music playlists
     * and Liked Songs. Validates the session first, caches in memory until
     * [force] is requested or the session changes, and never polls.
     */
    fun loadYouTubeMusicPlaylists(force: Boolean = false) {
        val controller = webSessions ?: return
        val importer = importers.importer(ImportSource.YOUTUBE_MUSIC_WEB) ?: return
        val currentFetch = _ytFetch.value
        if (!force && (currentFetch.loading || currentFetch.loaded)) return

        ytFetchJob?.cancel()
        ytFetchJob = viewModelScope.launch {
            val session = controller.validate(force = force)
            if (session !is YouTubeWebSessionState.SignedIn) {
                _ytFetch.value = RemoteFetchState()
                return@launch
            }
            _ytFetch.update { it.copy(loading = true, error = null) }
            when (val result = importer.listPlaylists()) {
                is SourceResult.Success -> _ytFetch.value = RemoteFetchState(
                    loading = false,
                    loaded = true,
                    playlists = result.value,
                    error = null,
                )
                is SourceResult.Missing -> _ytFetch.value = RemoteFetchState(
                    loading = false,
                    loaded = true,
                    playlists = emptyList(),
                    error = null,
                )
                is SourceResult.Failed -> {
                    if (result.error is SourceError.Unauthorized) {
                        controller.markExpired()
                        _ytFetch.value = RemoteFetchState()
                    } else {
                        _ytFetch.update {
                            it.copy(loading = false, error = result.error)
                        }
                    }
                }
            }
        }
    }

    fun onWebSignedIn() {
        viewModelScope.launch {
            val state = webSessions?.onSignedIn()
            if (state is YouTubeWebSessionState.SignedIn) {
                loadYouTubeMusicPlaylists(force = true)
            }
        }
    }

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
