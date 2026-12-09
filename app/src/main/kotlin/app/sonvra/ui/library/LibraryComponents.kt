package app.sonvra.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import app.sonvra.core.designsystem.component.SonvraLoadingIndicator
import app.sonvra.core.designsystem.component.skeleton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.Track
import app.sonvra.ui.art.ArtworkResolution
import app.sonvra.ui.components.ExpressiveActionSheet
import app.sonvra.ui.components.ExpressiveMenuAction
import app.sonvra.ui.downloads.DownloadAction
import app.sonvra.ui.downloads.downloadActionIcon
import app.sonvra.ui.downloads.downloadActionLabel
import app.sonvra.ui.downloads.downloadStatusIcon
import app.sonvra.ui.downloads.downloadStatusLabel
import app.sonvra.ui.downloads.showsDownloadIndicator
import app.sonvra.ui.player.TrackArtwork

@Composable
fun trackTitle(track: Track): String =
    track.title.ifBlank { stringResource(R.string.library_unknown_title) }

@Composable
fun trackArtist(track: Track): String =
    track.artist.ifBlank { stringResource(R.string.library_unknown_artist) }

@Composable
fun trackSubtitle(track: Track): String {
    val artist = trackArtist(track)
    val album = track.album?.takeIf { it.isNotBlank() }
    return if (album != null) "$artist · $album" else artist
}

@Composable
fun albumTitle(album: Album): String =
    album.title.ifBlank { stringResource(R.string.library_unknown_album) }

@Composable
fun albumArtist(album: Album): String =
    album.artist.ifBlank { stringResource(R.string.library_unknown_artist) }

@Composable
fun LibraryTrackRow(
    track: Track,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = SonvraShapes.Card,
    showFavorite: Boolean = true,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    sourceLabel: String? = null,
    loading: Boolean = false,
    skeleton: Boolean = false,
    current: Boolean = false,
    downloadStatus: DownloadStatus? = null,
    downloadAction: DownloadAction? = null,
    onDownloadAction: ((DownloadAction) -> Unit)? = null,
) {
    val container = if (current) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val content = if (current) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondary = if (current) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .clickable(enabled = !skeleton, onClick = onClick)
            .padding(
                horizontal = SonvraSpacing.Small,
                vertical = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = track.artworkUri,
            modifier = Modifier
                .size(SonvraSizes.Medium)
                .skeleton(skeleton, SonvraShapes.Small),
            shape = SonvraShapes.Small,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = trackTitle(track),
                style = if (current) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.bodyLarge
                },
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
            )
            Text(
                text = trackSubtitle(track),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
            )
            if (sourceLabel != null && !skeleton) {
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (loading && !skeleton) {
            SonvraLoadingIndicator(
                modifier = Modifier.size(SonvraSizes.Glyph),
            )
            Spacer(Modifier.width(SonvraSpacing.Small))
        }
        if (showsDownloadIndicator(downloadStatus) && !skeleton) {
            downloadStatusIcon(downloadStatus)?.let { icon ->
                Icon(
                    imageVector = icon,
                    contentDescription = downloadStatusLabel(downloadStatus),
                    tint = when (downloadStatus) {
                        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                        DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.primary
                        else -> secondary
                    },
                    modifier = Modifier
                        .padding(start = SonvraSpacing.Small)
                        .size(SonvraSizes.Glyph),
                )
            }
        }
        if (showFavorite && !skeleton) {
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (track.isFavorite) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Outlined.FavoriteBorder
                    },
                    contentDescription = stringResource(
                        if (track.isFavorite) {
                            R.string.library_favorite_remove
                        } else {
                            R.string.library_favorite_add
                        },
                    ),
                    tint = when {
                        current -> content
                        track.isFavorite -> MaterialTheme.colorScheme.primary
                        else -> secondary
                    },
                )
            }
        }
        if (!skeleton && (
                showFavorite ||
                    onAddToPlaylist != null ||
                    (downloadAction != null && onDownloadAction != null)
                )
        ) {
            var menuOpen by remember { mutableStateOf(false) }
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.track_more_actions),
                    tint = secondary,
                )
            }
            if (menuOpen) {
                val actions = buildList {
                    if (showFavorite) {
                        add(
                            ExpressiveMenuAction(
                                label = stringResource(
                                    if (track.isFavorite) {
                                        R.string.library_favorite_remove
                                    } else {
                                        R.string.library_favorite_add
                                    },
                                ),
                                icon = if (track.isFavorite) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Outlined.FavoriteBorder
                                },
                                onClick = onToggleFavorite,
                            ),
                        )
                    }
                    if (downloadAction != null && onDownloadAction != null) {
                        add(
                            ExpressiveMenuAction(
                                label = downloadActionLabel(downloadAction),
                                icon = downloadActionIcon(downloadAction),
                                destructive = downloadAction == DownloadAction.DELETE,
                                onClick = { onDownloadAction(downloadAction) },
                            ),
                        )
                    }
                    if (onAddToPlaylist != null) {
                        add(
                            ExpressiveMenuAction(
                                label = stringResource(R.string.playlist_add_to),
                                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                onClick = { onAddToPlaylist(track) },
                            ),
                        )
                    }
                }
                ExpressiveActionSheet(
                    onDismiss = { menuOpen = false },
                    title = trackTitle(track),
                    subtitle = trackSubtitle(track),
                    actions = actions,
                )
            }
        }
    }
}

/**
 * A 0-4 cover collage. Missing slots keep the placeholder tile so the shape is
 * stable while playlists are edited.
 */
@Composable
fun PlaylistCover(
    artworkUris: List<String>,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val uris = artworkUris.take(4)
    Box(
        modifier = modifier.clip(RoundedCornerShape(cornerRadius)),
    ) {
        when (uris.size) {
            0 -> TrackArtwork(
                artworkUri = null,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
            )
            1 -> TrackArtwork(
                artworkUri = uris[0],
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
            )
            2 -> Row(modifier = Modifier.fillMaxSize()) {
                CollageCell(uris[0], Modifier.weight(1f))
                CollageCell(uris[1], Modifier.weight(1f))
            }
            3 -> Row(modifier = Modifier.fillMaxSize()) {
                CollageCell(uris[0], Modifier.weight(1f))
                Column(modifier = Modifier.weight(1f)) {
                    CollageCell(uris[1], Modifier.weight(1f))
                    CollageCell(uris[2], Modifier.weight(1f))
                }
            }
            else -> Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f)) {
                    CollageCell(uris[0], Modifier.weight(1f))
                    CollageCell(uris[1], Modifier.weight(1f))
                }
                Row(modifier = Modifier.weight(1f)) {
                    CollageCell(uris[2], Modifier.weight(1f))
                    CollageCell(uris[3], Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CollageCell(artworkUri: String, modifier: Modifier = Modifier) {
    TrackArtwork(
        artworkUri = artworkUri,
        modifier = modifier.fillMaxSize(),
        cornerRadius = 0.dp,
    )
}

@Composable
fun AlbumGridCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(SonvraShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(SonvraSpacing.Small),
    ) {
        TrackArtwork(
            artworkUri = album.artworkUri,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = SonvraShapes.Small,
            contentDescription = "${albumTitle(album)} by ${albumArtist(album)}",
            resolution = ArtworkResolution.Card,
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = albumTitle(album),
            style = MaterialTheme.typography.titleSmallEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = albumArtist(album),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = pluralStringResource(
                R.plurals.library_song_count,
                album.trackCount,
                album.trackCount,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ArtistListRow(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = SonvraShapes.Card,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(
                horizontal = SonvraSpacing.Small,
                vertical = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = artist.artworkUri,
            modifier = Modifier.size(SonvraSizes.Medium),
            shape = SonvraShapes.Pill,
            contentDescription = artist.name,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.library_song_count,
                    artist.trackCount,
                    artist.trackCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun LibraryPermissionPrompt(
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SonvraSpacing.ExtraLarge,
                vertical = SonvraSpacing.Large,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.library_permission_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = stringResource(R.string.library_permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(SonvraSpacing.Medium))
        Button(onClick = onRequestPermission) {
            Text(stringResource(R.string.library_permission_action))
        }
        TextButton(onClick = onOpenAppSettings) {
            Text(stringResource(R.string.library_permission_settings))
        }
    }
}

@Composable
fun LibraryMessage(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SonvraSpacing.ExtraLarge,
                vertical = SonvraSpacing.Large,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(SonvraSpacing.Medium))
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun LibraryScanningIndicator(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SonvraLoadingIndicator(
            modifier = Modifier.size(SonvraSizes.Glyph),
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Text(
            text = stringResource(R.string.library_scanning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
