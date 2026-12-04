package app.sonvra.ui.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val permissionGranted: Boolean = false,
    val scanning: Boolean = false,
    val songs: List<Track> = emptyList(),
    val favorites: List<Track> = emptyList(),
    val downloads: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val error: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val songs: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
) {
    val hasQuery: Boolean get() = query.isNotBlank()
    val isEmpty: Boolean
        get() = hasQuery && songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

@OptIn(FlowPreview::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val permission = MutableStateFlow(hasAudioPermission())
    private val scanning = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)

    private data class Lists(
        val songs: List<Track>,
        val favorites: List<Track>,
        val albums: List<Album>,
        val artists: List<Artist>,
    )

    private val lists: Flow<Lists> = combine(
        repository.tracks(),
        repository.favoriteTracks(),
        repository.albums(),
        repository.artists(),
    ) { songs, favorites, albums, artists ->
        Lists(songs, favorites, albums, artists)
    }

    private val extras: Flow<Pair<List<Track>, List<Track>>> = combine(
        repository.downloadedTracks(),
        repository.recentTracks(RECENT_LIMIT),
    ) { downloads, recent -> downloads to recent }

    val state: StateFlow<LibraryUiState> = combine(
        lists,
        extras,
        permission,
        scanning,
        error,
    ) { current, extra, granted, isScanning, message ->
        LibraryUiState(
            permissionGranted = granted,
            scanning = isScanning,
            songs = current.songs,
            favorites = current.favorites,
            downloads = extra.first,
            recent = extra.second,
            albums = current.albums,
            artists = current.artists,
            error = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(permissionGranted = permission.value),
    )

    private val query = MutableStateFlow("")

    val searchState: StateFlow<SearchUiState> = query
        .debounce(SEARCH_DEBOUNCE_MS)
        .flatMapLatest { value ->
            if (value.isBlank()) {
                flowOf(SearchUiState(query = value))
            } else {
                combine(
                    repository.searchTracks(value),
                    repository.searchAlbums(value),
                    repository.searchArtists(value),
                ) { songs, albums, artists ->
                    SearchUiState(query = value, songs = songs, albums = albums, artists = artists)
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SearchUiState(),
        )

    init {
        refreshPermission()
    }

    fun refreshPermission() {
        val granted = hasAudioPermission()
        permission.value = granted
        if (granted) {
            viewModelScope.launch { repository.ensureFresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            scanning.value = true
            error.value = null
            val result = repository.scan()
            scanning.value = false
            when {
                !result.permissionGranted -> permission.value = false
                result.error != null -> error.value = result.error
            }
        }
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch {
            repository.setFavorite(track.id, !track.isFavorite)
        }
    }

    fun onSearchQueryChange(value: String) {
        query.value = value
    }

    fun albumTracks(albumId: String): Flow<List<Track>> = repository.albumTracks(albumId)

    fun artistTracks(artist: String): Flow<List<Track>> = repository.artistTracks(artist)

    private fun hasAudioPermission(): Boolean {
        val permissionName = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permissionName) ==
            PackageManager.PERMISSION_GRANTED
    }

    companion object {
        const val RECENT_LIMIT = 20
        private const val SEARCH_DEBOUNCE_MS = 250L

        val AUDIO_PERMISSION: String
            get() = if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
    }
}
