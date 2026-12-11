package app.sonvra.ui.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.LibraryFilter
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibrarySurface
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.SourceSearchGroup
import app.sonvra.core.domain.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryViews(
    val songs: LibraryView = LibraryView(),
    val albums: LibraryView = LibraryView(),
    val artists: LibraryView = LibraryView(),
) {
    fun of(surface: LibrarySurface): LibraryView = when (surface) {
        LibrarySurface.SONGS -> songs
        LibrarySurface.ALBUMS -> albums
        LibrarySurface.ARTISTS -> artists
    }

    fun with(surface: LibrarySurface, view: LibraryView): LibraryViews = when (surface) {
        LibrarySurface.SONGS -> copy(songs = view)
        LibrarySurface.ALBUMS -> copy(albums = view)
        LibrarySurface.ARTISTS -> copy(artists = view)
    }
}

data class LibraryUiState(
    val permissionGranted: Boolean = false,
    val scanning: Boolean = false,
    val songs: List<Track> = emptyList(),
    val librarySongs: List<Track> = emptyList(),
    val libraryAlbums: List<Album> = emptyList(),
    val libraryArtists: List<Artist> = emptyList(),
    val favorites: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val views: LibraryViews = LibraryViews(),
    val filterArtists: List<String> = emptyList(),
    val filterAlbums: List<String> = emptyList(),
    val error: String? = null,
)

data class ExternalSearchSeed(
    val query: String = "",
    val version: Long = 0L,
)

data class SearchUiState(
    val query: String = "",
    val songs: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val remote: List<SourceSearchGroup> = emptyList(),
    val searching: Boolean = false,
) {
    val hasQuery: Boolean get() = query.isNotBlank()
    val hasRemoteTracks: Boolean get() = remote.any { it.tracks.isNotEmpty() }
    val isEmpty: Boolean
        get() = hasQuery && songs.isEmpty() && albums.isEmpty() && artists.isEmpty() &&
            !hasRemoteTracks
}

@OptIn(FlowPreview::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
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

    private data class Viewed(
        val songs: List<Track>,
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

    private val recent: Flow<List<Track>> = repository.recentTracks(RECENT_LIMIT)

    val views: StateFlow<LibraryViews> = combine(
        settingsRepository.libraryView(LibrarySurface.SONGS),
        settingsRepository.libraryView(LibrarySurface.ALBUMS),
        settingsRepository.libraryView(LibrarySurface.ARTISTS),
    ) { songs, albums, artists ->
        LibraryViews(songs = songs, albums = albums, artists = artists)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryViews(),
    )

    private val viewedLists: Flow<Viewed> = views.flatMapLatest { current ->
        combine(
            repository.librarySongs(current.songs),
            repository.libraryAlbums(current.albums),
            repository.libraryArtists(current.artists),
        ) { songs, albums, artists ->
            Viewed(songs = songs, albums = albums, artists = artists)
        }
    }

    private data class Core(
        val lists: Lists,
        val recent: List<Track>,
        val viewed: Viewed,
        val views: LibraryViews,
    )

    private val core: Flow<Core> = combine(lists, recent, viewedLists, views) {
            current, recentTracks, viewed, currentViews ->
        Core(current, recentTracks, viewed, currentViews)
    }

    val state: StateFlow<LibraryUiState> = combine(
        core,
        permission,
        scanning,
        error,
    ) { current, granted, isScanning, message ->
        val artists = current.lists.songs
            .map { it.artist }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
        val albums = current.lists.songs
            .mapNotNull { it.album?.takeIf(String::isNotBlank) }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
        LibraryUiState(
            permissionGranted = granted,
            scanning = isScanning,
            songs = current.lists.songs,
            librarySongs = current.viewed.songs,
            libraryAlbums = current.viewed.albums,
            libraryArtists = current.viewed.artists,
            favorites = current.lists.favorites,
            recent = current.recent,
            albums = current.lists.albums,
            artists = current.lists.artists,
            views = current.views,
            filterArtists = artists,
            filterAlbums = albums,
            error = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(permissionGranted = permission.value),
    )

    private val query = MutableStateFlow("")
    private val _searchQuerySeed = MutableStateFlow(ExternalSearchSeed())
    val searchQuerySeed: StateFlow<ExternalSearchSeed> = _searchQuerySeed.asStateFlow()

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
                    flow { emit(musicRepository.searchAll(value)) },
                ) { songs, albums, artists, remote ->
                    SearchUiState(
                        query = value,
                        songs = songs,
                        albums = albums,
                        artists = artists,
                        remote = remote,
                    )
                }.onStart {
                    // Show the result-shaped skeleton while the four sources are
                    // still working instead of a premature "no results".
                    emit(SearchUiState(query = value, searching = true))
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
            repository.setFavorite(track, !track.isFavorite)
        }
    }

    fun onSearchQueryChange(value: String) {
        query.value = value
    }

    /** Programmatic query entry (e.g. Home mood tile) that should sync into SearchScreen's field. */
    fun seedSearchQuery(value: String) {
        query.value = value
        _searchQuerySeed.value = ExternalSearchSeed(
            query = value,
            version = _searchQuerySeed.value.version + 1L,
        )
    }

    fun albumTracks(albumId: String): Flow<List<Track>> = repository.albumTracks(albumId)

    fun artistTracks(artist: String): Flow<List<Track>> = repository.artistTracks(artist)

    fun setSortField(surface: LibrarySurface, field: LibrarySortField) {
        updateView(surface) { it.copy(sortField = field) }
    }

    fun toggleSortDirection(surface: LibrarySurface) {
        updateView(surface) { it.copy(direction = it.direction.toggled()) }
    }

    fun setFilter(surface: LibrarySurface, filter: LibraryFilter) {
        updateView(surface) { it.copy(filter = filter) }
    }

    private fun updateView(surface: LibrarySurface, transform: (LibraryView) -> LibraryView) {
        val next = transform(views.value.of(surface))
        viewModelScope.launch {
            settingsRepository.setLibraryView(surface, next)
        }
    }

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
