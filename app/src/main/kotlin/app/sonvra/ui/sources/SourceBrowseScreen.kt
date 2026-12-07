package app.sonvra.ui.sources

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Button
import app.sonvra.core.designsystem.component.SonvraLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sonvra.R
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.BrowseKind
import app.sonvra.core.domain.SourcePlaylist
import app.sonvra.core.domain.Track
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.library.LibraryTrackRow
import app.sonvra.ui.library.trackSubtitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceBrowseScreen(
    viewModel: BrowseViewModel,
    title: String?,
    onBack: () -> Unit,
    onOpen: (kind: BrowseKind, id: String, title: String) -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val kind = runCatching { BrowseKind.valueOf(viewModel.kindName) }
        .getOrDefault(BrowseKind.ARTISTS)

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = state.page.title ?: title ?: when (kind) {
                        BrowseKind.ARTISTS -> stringResource(R.string.sources_browse_artists)
                        BrowseKind.ALBUMS -> stringResource(R.string.sources_browse_albums)
                        BrowseKind.PLAYLISTS -> stringResource(R.string.sources_browse_playlists)
                        BrowseKind.ARTIST -> stringResource(R.string.sources_browse_artist)
                        BrowseKind.ALBUM -> stringResource(R.string.sources_browse_album)
                        BrowseKind.PLAYLIST -> stringResource(R.string.sources_browse_playlist)
                        BrowseKind.ROOT -> stringResource(R.string.sources_browse)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            },
        )

        when {
            state.loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                SonvraLoadingIndicator()
            }
            state.error != null -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text(
                        text = sourceErrorText(state.error!!),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = viewModel::load,
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        Text(stringResource(R.string.lyrics_error_retry))
                    }
                }
            }
            else -> BrowseBody(
                kind = kind,
                state = state,
                onOpen = onOpen,
                onPlayTracks = onPlayTracks,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = onAddToPlaylist,
                downloads = downloads,
            )
        }
    }
}

@Composable
private fun BrowseBody(
    kind: BrowseKind,
    state: BrowseUiState,
    onOpen: (BrowseKind, String, String) -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val page = state.page
    when (kind) {
        BrowseKind.ARTISTS, BrowseKind.ALBUMS, BrowseKind.PLAYLISTS -> LazyColumn {
            items(page.artists, key = { it.id }) { artist ->
                ArtistRow(artist) { onOpen(BrowseKind.ARTIST, artist.id, artist.name) }
            }
            items(page.albums, key = { it.id }) { album ->
                AlbumRow(album) { onOpen(BrowseKind.ALBUM, album.id, album.title) }
            }
            items(page.playlists, key = { it.id }) { playlist ->
                PlaylistRow(playlist) {
                    onOpen(BrowseKind.PLAYLIST, playlist.id, playlist.name)
                }
            }
        }
        BrowseKind.ARTIST -> LazyColumn {
            items(page.albums, key = { it.id }) { album ->
                AlbumRow(album) { onOpen(BrowseKind.ALBUM, album.id, album.title) }
            }
        }
        BrowseKind.ALBUM, BrowseKind.PLAYLIST -> LazyColumn {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { onPlayTracks(page.tracks, 0) }) {
                        Text(stringResource(R.string.action_play))
                    }
                    Button(onClick = { onAddToQueue(page.tracks) }) {
                        Text(stringResource(R.string.playlist_add_to_queue))
                    }
                }
            }
            items(page.tracks, key = { "${it.sourceId}:${it.id}" }) { track ->
                val download = downloads.stateOf(track)
                LibraryTrackRow(
                    track = track,
                    onClick = { onPlayTracks(page.tracks, page.tracks.indexOf(track)) },
                    onToggleFavorite = {},
                    showFavorite = false,
                    onAddToPlaylist = onAddToPlaylist,
                    downloadStatus = download.status,
                    downloadAction = download.menuAction,
                    onDownloadAction = { action -> downloads.onAction(track, action) },
                )
            }
        }
        BrowseKind.ROOT -> Unit
    }
}

@Composable
private fun ArtistRow(artist: Artist, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(artist.name) },
        supportingContent = {
            Text(pluralStringResource(R.plurals.sources_browse_album_count, artist.trackCount, artist.trackCount))
        },
        modifier = Modifier
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick),
    )
}

@Composable
private fun AlbumRow(album: Album, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(album.title) },
        supportingContent = { Text(album.artist) },
        modifier = Modifier
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick),
    )
}

@Composable
private fun PlaylistRow(playlist: SourcePlaylist, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(playlist.name) },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.PlaylistAdd,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 4.dp),
                )
                Text(pluralStringResource(R.plurals.playlist_count_short, playlist.trackCount, playlist.trackCount))
            }
        },
        modifier = Modifier
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick),
    )
}
