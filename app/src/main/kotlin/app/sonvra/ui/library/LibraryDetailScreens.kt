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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.Track
import app.sonvra.ui.player.TrackArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    album: Album?,
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    val title = album?.let { albumTitle(it) }
        ?: tracks.firstOrNull()?.album?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.library_unknown_album)
    val artist = album?.let { albumArtist(it) }
        ?: tracks.firstOrNull()?.let { trackArtist(it) }
        ?: stringResource(R.string.library_unknown_artist)

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            },
        )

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
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                AlbumHeader(
                    artworkUri = album?.artworkUri ?: tracks.first().artworkUri,
                    title = title,
                    artist = artist,
                    trackCount = tracks.size,
                    onPlayAll = { onPlayTracks(tracks, 0) },
                )
            }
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
}

@Composable
private fun AlbumHeader(
    artworkUri: String?,
    title: String,
    artist: String,
    trackCount: Int,
    onPlayAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = artworkUri,
            modifier = Modifier.size(128.dp),
            cornerRadius = 12.dp,
            contentDescription = "${title} by ${artist}",
        )
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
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
            Spacer(Modifier.height(4.dp))
            FilledTonalButton(onClick = onPlayAll) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_play_all))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    artist: Artist?,
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    val name = artist?.name?.takeIf { it.isNotBlank() }
        ?: tracks.firstOrNull()?.artist?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.library_unknown_artist)

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            },
        )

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
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                ArtistHeader(
                    artworkUri = artist?.artworkUri ?: tracks.first().artworkUri,
                    name = name,
                    trackCount = tracks.size,
                    onPlayAll = { onPlayTracks(tracks, 0) },
                )
            }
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = artworkUri,
            modifier = Modifier.size(128.dp),
            cornerRadius = 64.dp,
            contentDescription = name,
        )
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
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
            Spacer(Modifier.height(4.dp))
            FilledTonalButton(onClick = onPlayAll) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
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
