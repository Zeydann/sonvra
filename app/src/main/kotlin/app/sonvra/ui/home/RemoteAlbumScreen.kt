package app.sonvra.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import app.sonvra.core.designsystem.component.SonvraLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.domain.Track
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.library.LibraryTrackRow
import app.sonvra.ui.player.TrackArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteAlbumScreen(
    state: RemoteAlbumUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> SonvraLoadingIndicator(
                    modifier = Modifier.align(Alignment.Center),
                )

                state.failed || state.album == null -> RemoteAlbumMessage(
                    message = stringResource(R.string.remote_album_error),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = onRetry,
                )

                state.tracks.isEmpty() -> RemoteAlbumMessage(
                    message = stringResource(R.string.remote_album_empty),
                    actionLabel = null,
                    onAction = null,
                )

                else -> RemoteAlbumContent(
                    state = state,
                    onPlayTracks = onPlayTracks,
                    onAddToPlaylist = onAddToPlaylist,
                    downloads = downloads,
                )
            }
        }
    }
}

@Composable
private fun RemoteAlbumContent(
    state: RemoteAlbumUiState,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val album = state.album ?: return
    val tracks = state.tracks
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TrackArtwork(
                    artworkUri = album.artworkUri,
                    modifier = Modifier.size(240.dp),
                    cornerRadius = 20.dp,
                    contentDescription = "${album.title} by ${album.artist}",
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (album.artist.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = album.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { onPlayTracks(tracks, 0) }) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.remote_album_play_all))
                    }
                    OutlinedButton(
                        onClick = { onPlayTracks(tracks.shuffled(), 0) },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.remote_album_shuffle))
                    }
                }
            }
        }
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            val download = downloads.stateOf(track)
            LibraryTrackRow(
                track = track,
                onClick = { onPlayTracks(tracks, index) },
                onToggleFavorite = {},
                showFavorite = false,
                onAddToPlaylist = onAddToPlaylist,
                downloadStatus = download.status,
                downloadAction = download.menuAction,
                onDownloadAction = { action -> downloads.onAction(track, action) },
            )
        }
    }
}

@Composable
private fun RemoteAlbumMessage(
    message: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}
