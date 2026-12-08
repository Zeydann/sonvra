package app.sonvra.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.LibraryFilter
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibrarySurface
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.Track
import app.sonvra.ui.components.ExpressiveHeader
import app.sonvra.ui.components.PillTabRow
import app.sonvra.ui.components.TonalCircleAction
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.downloads.DownloadsList
import app.sonvra.ui.downloads.DownloadsUiState

private enum class LibraryTab(@param:StringRes val labelRes: Int) {
    SONGS(R.string.filter_songs),
    ALBUMS(R.string.library_albums),
    ARTISTS(R.string.library_artists),
    LIKED(R.string.library_liked),
    DOWNLOADS(R.string.library_downloads),
    PLAYLISTS(R.string.library_playlists),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    playlists: List<Playlist>,
    recentlyDeleted: DeletedPlaylist?,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onSortFieldChange: (LibrarySurface, LibrarySortField) -> Unit,
    onToggleSortDirection: (LibrarySurface) -> Unit,
    onFilterChange: (LibrarySurface, LibraryFilter) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Playlist, String) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit,
    onUndoDeletePlaylist: () -> Unit,
    onDismissUndoDelete: () -> Unit,
    onImportPlaylists: () -> Unit,
    downloads: DownloadsUiState,
    downloadActions: DownloadActions,
    currentTrack: Track? = null,
    ytMusicPlaylists: YouTubeMusicPlaylistsUiState = YouTubeMusicPlaylistsUiState(),
    onLoadYtMusicPlaylists: () -> Unit = {},
    onRefreshYtMusicPlaylists: () -> Unit = {},
    onImportYtMusicPlaylist: (RemotePlaylistSummary) -> Unit = {},
    onSignInYtMusic: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(LibraryTab.SONGS) }

    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveHeader(
            title = stringResource(R.string.nav_library),
            trailing = {
                TonalCircleAction(
                    icon = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                    onClick = onRefresh,
                )
            },
        )

        if (tab != LibraryTab.DOWNLOADS && state.scanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (tab != LibraryTab.DOWNLOADS && state.error != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = SonvraSpacing.Medium,
                        vertical = SonvraSpacing.ExtraSmall,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_scan_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRefresh) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }

        PillTabRow(
            labels = LibraryTab.entries.map { stringResource(it.labelRes) },
            selectedIndex = LibraryTab.entries.indexOf(tab),
            onSelect = { index -> tab = LibraryTab.entries[index] },
        )

        Surface(
            shape = SonvraShapes.Panel,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    start = SonvraSpacing.Small,
                    end = SonvraSpacing.Small,
                    bottom = SonvraSpacing.Small,
                ),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!state.permissionGranted && tab != LibraryTab.DOWNLOADS && tab != LibraryTab.PLAYLISTS) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        LibraryPermissionPrompt(
                            onRequestPermission = onRequestPermission,
                            onOpenAppSettings = onOpenAppSettings,
                        )
                    }
                    return@Column
                }

                when (tab) {
                    LibraryTab.SONGS -> LibraryViewBar(
                        surface = LibrarySurface.SONGS,
                        view = state.views.songs,
                        filterArtists = state.filterArtists,
                        filterAlbums = state.filterAlbums,
                        onSortFieldChange = { onSortFieldChange(LibrarySurface.SONGS, it) },
                        onToggleDirection = { onToggleSortDirection(LibrarySurface.SONGS) },
                        onFilterChange = { onFilterChange(LibrarySurface.SONGS, it) },
                    )
                    LibraryTab.ALBUMS -> LibraryViewBar(
                        surface = LibrarySurface.ALBUMS,
                        view = state.views.albums,
                        filterArtists = state.filterArtists,
                        filterAlbums = state.filterAlbums,
                        onSortFieldChange = { onSortFieldChange(LibrarySurface.ALBUMS, it) },
                        onToggleDirection = { onToggleSortDirection(LibrarySurface.ALBUMS) },
                        onFilterChange = { onFilterChange(LibrarySurface.ALBUMS, it) },
                    )
                    LibraryTab.ARTISTS -> LibraryViewBar(
                        surface = LibrarySurface.ARTISTS,
                        view = state.views.artists,
                        filterArtists = state.filterArtists,
                        filterAlbums = state.filterAlbums,
                        onSortFieldChange = { onSortFieldChange(LibrarySurface.ARTISTS, it) },
                        onToggleDirection = { onToggleSortDirection(LibrarySurface.ARTISTS) },
                        onFilterChange = { onFilterChange(LibrarySurface.ARTISTS, it) },
                    )
                    else -> Unit
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (tab) {
                        LibraryTab.SONGS -> SongList(
                            tracks = state.librarySongs,
                            emptyTitle = R.string.library_songs_empty_title,
                            emptyBody = R.string.library_songs_empty_body,
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onAddToPlaylist = onAddToPlaylist,
                            downloads = downloadActions,
                            currentTrack = currentTrack,
                        )

                        LibraryTab.ALBUMS -> AlbumGrid(
                            albums = state.libraryAlbums,
                            onOpenAlbum = onOpenAlbum,
                        )

                        LibraryTab.ARTISTS -> ArtistList(
                            artists = state.libraryArtists,
                            onOpenArtist = onOpenArtist,
                        )

                        LibraryTab.LIKED -> SongList(
                            tracks = state.favorites,
                            emptyTitle = R.string.library_liked_empty_title,
                            emptyBody = R.string.library_liked_empty_body,
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onAddToPlaylist = onAddToPlaylist,
                            downloads = downloadActions,
                            currentTrack = currentTrack,
                        )

                        LibraryTab.DOWNLOADS -> DownloadsList(
                            state = downloads,
                            currentTrack = currentTrack,
                            onPlayTrack = { track ->
                                val tracks = downloads.completedTracks
                                val index = tracks.indexOfFirst {
                                    it.sourceId == track.sourceId && it.id == track.id
                                }
                                if (index >= 0) onPlayTracks(tracks, index)
                            },
                            onAction = downloadActions.onAction,
                        )

                        LibraryTab.PLAYLISTS -> PlaylistsTabContent(
                            playlists = playlists,
                            recentlyDeleted = recentlyDeleted,
                            onOpenPlaylist = onOpenPlaylist,
                            onCreate = onCreatePlaylist,
                            onRename = onRenamePlaylist,
                            onDelete = onDeletePlaylist,
                            onUndoDelete = onUndoDeletePlaylist,
                            onDismissUndo = onDismissUndoDelete,
                            onImport = onImportPlaylists,
                            ytMusicState = ytMusicPlaylists,
                            onLoadYtMusic = onLoadYtMusicPlaylists,
                            onRefreshYtMusic = onRefreshYtMusicPlaylists,
                            onImportYtMusicPlaylist = onImportYtMusicPlaylist,
                            onSignInYtMusic = onSignInYtMusic,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SongList(
    tracks: List<Track>,
    @StringRes emptyTitle: Int,
    @StringRes emptyBody: Int,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    downloads: DownloadActions = DownloadActions(),
    currentTrack: Track? = null,
) {
    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LibraryMessage(
                title = stringResource(emptyTitle),
                body = stringResource(emptyBody),
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = SonvraSpacing.Small,
            end = SonvraSpacing.Small,
            top = SonvraSpacing.ExtraSmall,
            bottom = SonvraSpacing.Medium,
        ),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
    ) {
        itemsIndexed(
            items = tracks,
            key = { _, track -> track.id },
            contentType = { _, _ -> "track" },
        ) { index, track ->
            val download = downloads.stateOf(track)
            LibraryTrackRow(
                track = track,
                shape = groupedItemShape(index, tracks.size),
                onClick = { onPlayTracks(tracks, index) },
                onToggleFavorite = { onToggleFavorite(track) },
                onAddToPlaylist = onAddToPlaylist,
                downloadStatus = download.status,
                downloadAction = download.menuAction,
                onDownloadAction = { action -> downloads.onAction(track, action) },
                current = currentTrack.matches(track),
            )
        }
    }
}

private fun Track?.matches(track: Track): Boolean =
    this != null && sourceId == track.sourceId && id == track.id

@Composable
private fun AlbumGrid(
    albums: List<Album>,
    onOpenAlbum: (Album) -> Unit,
) {
    if (albums.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LibraryMessage(
                title = stringResource(R.string.library_albums_empty_title),
                body = stringResource(R.string.library_albums_empty_body),
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = SonvraSizes.GridMinCell),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(SonvraSpacing.Small),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        items(
            items = albums,
            key = { it.id },
            contentType = { "album" },
        ) { album ->
            AlbumGridCard(
                album = album,
                onClick = { onOpenAlbum(album) },
            )
        }
    }
}

@Composable
private fun ArtistList(
    artists: List<Artist>,
    onOpenArtist: (Artist) -> Unit,
) {
    if (artists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LibraryMessage(
                title = stringResource(R.string.library_artists_empty_title),
                body = stringResource(R.string.library_artists_empty_body),
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = SonvraSpacing.Small,
            end = SonvraSpacing.Small,
            top = SonvraSpacing.ExtraSmall,
            bottom = SonvraSpacing.Medium,
        ),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
    ) {
        itemsIndexed(
            items = artists,
            key = { _, artist -> artist.id },
            contentType = { _, _ -> "artist" },
        ) { index, artist ->
            ArtistListRow(
                artist = artist,
                shape = groupedItemShape(index, artists.size),
                onClick = { onOpenArtist(artist) },
            )
        }
    }
}

private val previewTracks = listOf(
    Track(
        id = "1",
        title = "Aurora Drift",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        durationMs = 24_000L,
        isFavorite = true,
    ),
    Track(
        id = "2",
        title = "Night Bus",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        durationMs = 24_000L,
    ),
)

@Preview(showBackground = true)
@Composable
private fun LibraryScreenPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LibraryScreen(
            state = LibraryUiState(
                permissionGranted = true,
                songs = previewTracks,
                favorites = previewTracks.take(1),
                albums = listOf(
                    Album(
                        id = "1",
                        title = "Debug Sessions",
                        artist = "Sonvra Test Tones",
                        trackCount = 2,
                    ),
                ),
                artists = listOf(
                    Artist(id = "Sonvra Test Tones", name = "Sonvra Test Tones", trackCount = 2),
                ),
            ),
            playlists = emptyList(),
            recentlyDeleted = null,
            onRequestPermission = {},
            onOpenAppSettings = {},
            onRefresh = {},
            onPlayTracks = { _, _ -> },
            onToggleFavorite = {},
            onAddToPlaylist = {},
            onOpenAlbum = {},
            onOpenArtist = {},
            onSortFieldChange = { _, _ -> },
            onToggleSortDirection = {},
            onFilterChange = { _, _ -> },
            onOpenPlaylist = {},
            onCreatePlaylist = {},
            onRenamePlaylist = { _, _ -> },
            onDeletePlaylist = {},
            onUndoDeletePlaylist = {},
            onDismissUndoDelete = {},
            onImportPlaylists = {},
            downloads = DownloadsUiState(),
            downloadActions = DownloadActions(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryPermissionPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LibraryScreen(
            state = LibraryUiState(permissionGranted = false),
            playlists = emptyList(),
            recentlyDeleted = null,
            onRequestPermission = {},
            onOpenAppSettings = {},
            onRefresh = {},
            onPlayTracks = { _, _ -> },
            onToggleFavorite = {},
            onAddToPlaylist = {},
            onOpenAlbum = {},
            onOpenArtist = {},
            onSortFieldChange = { _, _ -> },
            onToggleSortDirection = {},
            onFilterChange = { _, _ -> },
            onOpenPlaylist = {},
            onCreatePlaylist = {},
            onRenamePlaylist = { _, _ -> },
            onDeletePlaylist = {},
            onUndoDeletePlaylist = {},
            onDismissUndoDelete = {},
            onImportPlaylists = {},
            downloads = DownloadsUiState(),
            downloadActions = DownloadActions(),
        )
    }
}
