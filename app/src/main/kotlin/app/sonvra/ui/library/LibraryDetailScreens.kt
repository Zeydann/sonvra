package app.sonvra.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.Track
import app.sonvra.ui.art.ArtworkResolution
import app.sonvra.ui.components.ExpressiveTopBar
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.player.TrackArtwork

@Composable
fun AlbumDetailScreen(
    album: Album?,
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val title = album?.let { albumTitle(it) }
        ?: tracks.firstOrNull()?.album?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.library_unknown_album)
    val artist = album?.let { albumArtist(it) }
        ?: tracks.firstOrNull()?.let { trackArtist(it) }
        ?: stringResource(R.string.library_unknown_artist)

    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveTopBar(title = title, onBack = onBack)

        if (tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LibraryMessage(
                    title = stringResource(R.string.library_songs_empty_title),
                    body = stringResource(R.string.library_songs_empty_body),
                )
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = SonvraSpacing.Small,
                end = SonvraSpacing.Small,
                bottom = SonvraSpacing.Medium,
            ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        ) {
            item {
                AlbumHeader(
                    artworkUri = album?.artworkUri ?: tracks.first().artworkUri,
                    title = title,
                    artist = artist,
                    trackCount = tracks.size,
                    onPlayAll = { onPlayTracks(tracks, 0) },
                    onDownloadAll = if (tracks.any { downloads.stateOf(it).canDownload }) {
                        { downloads.onDownloadAll(tracks) }
                    } else {
                        null
                    },
                )
            }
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
                )
            }
        }
    }
}

@Composable
private fun AlbumHeader(
    artworkUri: String?,
    title: String,
    artist: String,
    trackCount: Int,
    onPlayAll: () -> Unit,
    onDownloadAll: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = SonvraSpacing.Small,
                vertical = SonvraSpacing.Medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = artworkUri,
            modifier = Modifier.size(SonvraSizes.DetailArtwork),
            shape = SonvraShapes.Artwork,
            contentDescription = "${title} by ${artist}",
            resolution = ArtworkResolution.Hero,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.library_song_count,
                    trackCount,
                    trackCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(SonvraSpacing.ExtraSmall))
            FilledTonalButton(
                onClick = onPlayAll,
                shape = SonvraShapes.Stadium,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                )
                Spacer(Modifier.width(SonvraSpacing.Small))
                Text(stringResource(R.string.action_play_all))
            }
            if (onDownloadAll != null) {
                Spacer(Modifier.height(SonvraSpacing.Small))
                DownloadAllButton(onDownloadAll)
            }
        }
    }
}

@Composable
private fun DownloadAllButton(onDownloadAll: () -> Unit) {
    FilledTonalButton(
        onClick = onDownloadAll,
        shape = SonvraShapes.Stadium,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Icon(
            imageVector = Icons.Filled.Download,
            contentDescription = null,
        )
        Spacer(Modifier.width(SonvraSpacing.Small))
        Text(stringResource(R.string.download_all))
    }
}

@Composable
fun ArtistDetailScreen(
    artist: Artist?,
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val name = artist?.name?.takeIf { it.isNotBlank() }
        ?: tracks.firstOrNull()?.artist?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.library_unknown_artist)

    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveTopBar(title = name, onBack = onBack)

        if (tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LibraryMessage(
                    title = stringResource(R.string.library_songs_empty_title),
                    body = stringResource(R.string.library_songs_empty_body),
                )
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = SonvraSpacing.Small,
                end = SonvraSpacing.Small,
                bottom = SonvraSpacing.Medium,
            ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        ) {
            item {
                ArtistHeader(
                    artworkUri = artist?.artworkUri ?: tracks.first().artworkUri,
                    name = name,
                    trackCount = tracks.size,
                    onPlayAll = { onPlayTracks(tracks, 0) },
                )
            }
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
                )
            }
        }
    }
}

@Composable
private fun ArtistHeader(
    artworkUri: String?,
    name: String,
    trackCount: Int,
    onPlayAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = SonvraSpacing.Small,
                vertical = SonvraSpacing.Medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = artworkUri,
            modifier = Modifier.size(SonvraSizes.DetailArtwork),
            shape = SonvraShapes.Pill,
            contentDescription = name,
            resolution = ArtworkResolution.Hero,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.library_song_count,
                    trackCount,
                    trackCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(SonvraSpacing.ExtraSmall))
            FilledTonalButton(
                onClick = onPlayAll,
                shape = SonvraShapes.Stadium,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                )
                Spacer(Modifier.width(SonvraSpacing.Small))
                Text(stringResource(R.string.action_play_all))
            }
        }
    }
}

private val detailTracks = listOf(
    Track(
        id = "1",
        title = "Aurora Drift",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        durationMs = 24_000L,
    ),
    Track(
        id = "2",
        title = "Night Bus",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        durationMs = 24_000L,
        isFavorite = true,
    ),
)

@Preview(showBackground = true)
@Composable
private fun AlbumDetailPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        AlbumDetailScreen(
            album = Album(
                id = "1",
                title = "Debug Sessions",
                artist = "Sonvra Test Tones",
                trackCount = 2,
            ),
            tracks = detailTracks,
            onBack = {},
            onPlayTracks = { _, _ -> },
            onToggleFavorite = {},
            onAddToPlaylist = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ArtistDetailPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        ArtistDetailScreen(
            artist = Artist(
                id = "Sonvra Test Tones",
                name = "Sonvra Test Tones",
                trackCount = 2,
            ),
            tracks = detailTracks,
            onBack = {},
            onPlayTracks = { _, _ -> },
            onToggleFavorite = {},
            onAddToPlaylist = {},
        )
    }
}
