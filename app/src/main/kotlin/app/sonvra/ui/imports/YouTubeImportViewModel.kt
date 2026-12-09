package app.sonvra.ui.imports

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.account.google.GoogleSignInLaunch
import app.sonvra.account.google.YouTubeAccountRepository
import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.ImportedPlaylist
import app.sonvra.core.domain.PlaylistImportProgress
import app.sonvra.core.domain.PlaylistImportReview
import app.sonvra.core.domain.PlaylistImporter
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SpotifyPlaylistLinks
import app.sonvra.core.domain.YouTubeAccountState
import app.sonvra.core.domain.YouTubeChannel
import app.sonvra.core.domain.YouTubePlaylistLinks
import app.sonvra.core.domain.YouTubeWebSessionController
import app.sonvra.core.domain.YouTubeWebSessionState
import app.sonvra.imports.PlaylistImportDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ImportTab { ACCOUNT, LINK }

enum class ImportPhase {
    /** Tab shows its start form. */
    IDLE,
    LISTING,
    PICKER,
    REVIEWING,
    REVIEW,
    IMPORTING,
    DONE,
}

data class YouTubeImportUiState(
    val tab: ImportTab = ImportTab.ACCOUNT,
    val phase: ImportPhase = ImportPhase.IDLE,
    val playlists: List<RemotePlaylistSummary> = emptyList(),
    val review: PlaylistImportReview? = null,
    val name: String = "",
    val link: String = "",
    val linkError: Boolean = false,
    val progress: PlaylistImportProgress? = null,
    val imported: ImportedPlaylist? = null,
    val error: SourceError? = null,
)

/**
 * Drives one import at a time. All routes (OAuth account, unofficial YouTube
 * Music web session, and public link) share the same M7 review and write steps,
 * so the screen only has to render a phase.
 */
@HiltViewModel
class YouTubeImportViewModel @Inject constructor(
    private val dispatcher: PlaylistImportDispatcher,
    private val accounts: YouTubeAccountRepository,
    webSessionController: Optional<YouTubeWebSessionController>,
) : ViewModel() {

    private val webSessions: YouTubeWebSessionController? = webSessionController.orElse(null)

    private val _state = MutableStateFlow(YouTubeImportUiState())
    val state: StateFlow<YouTubeImportUiState> = _state.asStateFlow()

    val accountState: StateFlow<YouTubeAccountState> = combine(
        accounts.state,
        webSessions?.state ?: flowOf(YouTubeWebSessionState.SignedOut),
    ) { oauth, web ->
        if (oauth is YouTubeAccountState.SignedIn) {
            oauth
        } else {
            when (web) {
                is YouTubeWebSessionState.SignedIn -> YouTubeAccountState.SignedIn(
                    YouTubeChannel(title = web.accountName.orEmpty()),
                )
                YouTubeWebSessionState.NeedsReauth -> YouTubeAccountState.NeedsReauth
                YouTubeWebSessionState.Offline -> YouTubeAccountState.Offline
                YouTubeWebSessionState.SignedOut -> oauth
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = accounts.state.value,
    )

    private var job: Job? = null
    private var directReviewStarted = false

    init {
        viewModelScope.launch {
            accounts.signOuts.collect { cancelWork() }
        }
        webSessions?.let { controller ->
            viewModelScope.launch {
                controller.state.collect { session ->
                    if (session == YouTubeWebSessionState.SignedOut) cancelWork()
                }
            }
        }
    }

    /** Launches straight into the M7 review sheet when opened from Library > Playlists. */
    fun startDirectReview(sourceName: String?, remotePlaylistId: String?) {
        if (directReviewStarted || remotePlaylistId.isNullOrBlank()) return
        val kind = sourceName?.let { runCatching { ImportSource.valueOf(it) }.getOrNull() }
            ?: ImportSource.YOUTUBE_MUSIC_WEB
        directReviewStarted = true
        review(kind, remotePlaylistId)
    }

    fun selectTab(tab: ImportTab) {
        cancelWork()
        _state.update {
            it.copy(
                tab = tab,
                phase = ImportPhase.IDLE,
                playlists = emptyList(),
                review = null,
                imported = null,
                error = null,
                progress = null,
                linkError = false,
            )
        }
    }

    fun setLink(link: String) {
        _state.update { it.copy(link = link, linkError = false, error = null) }
    }

    fun setName(name: String) {
        _state.update { it.copy(name = name) }
    }

    /** Refreshes the active account session once, then lists if the tab is open. */
    fun refreshAccount() {
        viewModelScope.launch {
            accounts.refreshChannel()
            webSessions?.validate(force = false)
            if (_state.value.tab == ImportTab.ACCOUNT &&
                _state.value.phase == ImportPhase.IDLE &&
                accountState.value is YouTubeAccountState.SignedIn
            ) {
                listAccountPlaylists()
            }
        }
    }

    fun signInIntent(): Intent? = (accounts.signInIntent() as? GoogleSignInLaunch.Ready)?.intent

    fun listAccountPlaylists() {
        val kind = activeAccountImportSource()
        val importer = dispatcher.importer(kind) ?: return
        start {
            _state.update {
                it.copy(phase = ImportPhase.LISTING, error = null, playlists = emptyList())
            }
            when (val result = importer.listPlaylists()) {
                is SourceResult.Success -> _state.update {
                    it.copy(phase = ImportPhase.PICKER, playlists = result.value)
                }
                is SourceResult.Missing -> fail(SourceError.Unavailable(result.what))
                is SourceResult.Failed -> fail(result.error)
            }
        }
    }

    fun reviewPlaylist(summary: RemotePlaylistSummary) {
        review(activeAccountImportSource(), summary.id)
    }

    fun reviewLink() {
        val link = _state.value.link
        val spotifyId = SpotifyPlaylistLinks.parseId(link)
        if (spotifyId != null) {
            review(ImportSource.SPOTIFY_LINK, spotifyId)
            return
        }
        val id = YouTubePlaylistLinks.parseId(link)
        if (id == null) {
            _state.update { it.copy(linkError = true) }
            return
        }
        review(ImportSource.YOUTUBE_PUBLIC_LINK, id)
    }

    fun importNow() {
        val current = _state.value
        val review = current.review ?: return
        val importer = importerFor(review.source) ?: return
        val name = current.name.trim().ifBlank { review.title }
        start {
            _state.update {
                it.copy(phase = ImportPhase.IMPORTING, error = null, progress = null)
            }
            when (
                val result = importer.importNew(review, name) { progress ->
                    _state.update { it.copy(progress = progress) }
                }
            ) {
                is SourceResult.Success -> _state.update {
                    it.copy(phase = ImportPhase.DONE, imported = result.value, progress = null)
                }
                is SourceResult.Missing -> fail(SourceError.Unavailable(result.what))
                is SourceResult.Failed -> fail(result.error)
            }
        }
    }

    fun cancelWork() {
        job?.cancel()
        job = null
        _state.update {
            it.copy(
                phase = if (it.review != null) ImportPhase.REVIEW else ImportPhase.IDLE,
                progress = null,
            )
        }
    }

    fun reset() {
        cancelWork()
        _state.update {
            YouTubeImportUiState(tab = it.tab, link = it.link)
        }
    }

    private fun activeAccountImportSource(): ImportSource =
        if (accounts.state.value is YouTubeAccountState.SignedIn) {
            ImportSource.YOUTUBE_ACCOUNT
        } else {
            ImportSource.YOUTUBE_MUSIC_WEB
        }

    private fun review(kind: ImportSource, remoteId: String) {
        val importer = importerFor(kind) ?: return
        start {
            _state.update {
                it.copy(
                    phase = ImportPhase.REVIEWING,
                    error = null,
                    review = null,
                    progress = null,
                    linkError = false,
                )
            }
            when (val result = importer.review(remoteId) { progress ->
                _state.update { it.copy(progress = progress) }
            }) {
                is SourceResult.Success -> _state.update {
                    it.copy(
                        phase = ImportPhase.REVIEW,
                        review = result.value,
                        name = result.value.title,
                        progress = null,
                    )
                }
                is SourceResult.Missing -> fail(SourceError.Unavailable(result.what))
                is SourceResult.Failed -> fail(result.error)
            }
        }
    }

    private fun fail(error: SourceError) {
        _state.update {
            it.copy(
                phase = if (it.review != null) ImportPhase.REVIEW else ImportPhase.IDLE,
                error = error,
                progress = null,
            )
        }
    }

    private fun importerFor(kind: ImportSource): PlaylistImporter? = dispatcher.importer(kind)

    private fun start(block: suspend () -> Unit) {
        this.job?.cancel()
        this.job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(phase = ImportPhase.IDLE, error = SourceError.Unavailable(e.message))
                }
            }
        }
    }
}
