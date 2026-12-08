@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.component.SonvraLoadingIndicator
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.domain.Track
import app.sonvra.ui.art.ArtworkResolution
import app.sonvra.ui.components.ExpressiveTopBar
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.library.LibraryTrackRow
import app.sonvra.ui.player.TrackArtwork

@Composable
fun RemoteAlbumScreen(
    state: RemoteAlbumUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveTopBar(
            title = state.album?.title.orEmpty(),
            onBack = onBack,
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading -> SonvraLoadingIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(SonvraSizes.Large),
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
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = SonvraSpacing.Medium,
            end = SonvraSpacing.Medium,
            bottom = SonvraSpacing.ExtraLarge,
        ),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
    ) {
        item(key = "header", contentType = "header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SonvraSpacing.Small, vertical = SonvraSpacing.Medium),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TrackArtwork(
                    artworkUri = album.artworkUri,
                    modifier = Modifier.size(236.dp),
                    shape = SonvraShapes.Artwork,
                    contentDescription = "${album.title} by ${album.artist}",
                    resolution = ArtworkResolution.Hero,
                )
                Spacer(Modifier.height(SonvraSpacing.Large))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (album.artist.isNotBlank()) {
                    Spacer(Modifier.height(SonvraSpacing.ExtraSmall))
                    Text(
                        text = album.artist,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(SonvraSpacing.Large))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
                ) {
                    Button(
                        onClick = { onPlayTracks(tracks, 0) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(SonvraSpacing.Small))
                        Text(
                            text = stringResource(R.string.remote_album_play_all),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                        )
                    }
                    FilledTonalButton(
                        onClick = { onPlayTracks(tracks.shuffled(), 0) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(SonvraSpacing.Small))
                        Text(
                            text = stringResource(R.string.remote_album_shuffle),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.height(SonvraSpacing.Small))
            }
        }
        itemsIndexed(
            items = tracks,
            key = { index, track -> "${track.id}:$index" },
            contentType = { _, _ -> "track" },
        ) { index, track ->
            val download = downloads.stateOf(track)
            LibraryTrackRow(
                track = track,
                shape = groupedItemShape(index, tracks.size),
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
            .padding(horizontal = SonvraSpacing.ExtraLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(SonvraSpacing.Medium))
            FilledTonalButton(
                onClick = onAction,
                shapes = ButtonDefaults.shapes(),
            ) { Text(actionLabel) }
        }
    }
}
