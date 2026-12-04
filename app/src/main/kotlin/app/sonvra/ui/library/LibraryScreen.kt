package app.sonvra.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.LibraryFilter
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibrarySurface
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.Track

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
) {
    var tab by rememberSaveable { mutableStateOf(LibraryTab.SONGS) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.nav_library)) },
            actions = {
                LibraryRefreshButton(onClick = onRefresh)
            },
        )

        if (!state.permissionGranted) {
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

        if (state.scanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (state.error != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            LibraryTab.entries.forEach { entry ->
                FilterChip(
                    selected = tab == entry,
                    onClick = { tab = entry },
                    label = { Text(stringResource(entry.labelRes)) },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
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
                )

                LibraryTab.DOWNLOADS -> SongList(
                    tracks = state.downloads,
                    emptyTitle = R.string.library_downloads_empty_title,
                    emptyBody = R.string.library_downloads_empty_body,
                    onPlayTracks = onPlayTracks,
                    onToggleFavorite = onToggleFavorite,
                    onAddToPlaylist = onAddToPlaylist,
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
                )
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
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            LibraryTrackRow(
                track = track,
                onClick = { onPlayTracks(tracks, index) },
                onToggleFavorite = { onToggleFavorite(track) },
                onAddToPlaylist = onAddToPlaylist,
            )
        }
    }
}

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
        columns = GridCells.Adaptive(minSize = 152.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(albums, key = { it.id }) { album ->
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
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        itemsIndexed(artists, key = { _, artist -> artist.id }) { _, artist ->
            ArtistListRow(
                artist = artist,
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
                downloads = previewTracks,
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
        )
    }
}
