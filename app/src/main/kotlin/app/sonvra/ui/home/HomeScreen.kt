package app.sonvra.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.component.EmptyState
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.Track
import app.sonvra.ui.library.LibraryPermissionPrompt
import app.sonvra.ui.library.LibraryRefreshButton
import app.sonvra.ui.library.LibraryTrackRow
import app.sonvra.ui.library.LibraryUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    library: LibraryUiState,
    debugTracks: List<Track>,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.app_name)) },
            navigationIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_sonvra_mark),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            },
            actions = {
                LibraryRefreshButton(onClick = onRefresh)
            },
        )

        if (!library.permissionGranted) {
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

        if (library.error != null) {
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

        when {
            library.recent.isNotEmpty() -> LibraryHome(
                state = library,
                debugTracks = debugTracks,
                onPlayTracks = onPlayTracks,
                onToggleFavorite = onToggleFavorite,
                onAddToPlaylist = onAddToPlaylist,
            )

            debugTracks.isNotEmpty() -> DebugHome(
                tracks = debugTracks,
                onPlayTracks = onPlayTracks,
                onAddToPlaylist = onAddToPlaylist,
            )

            else -> EmptyState(
                title = stringResource(R.string.library_songs_empty_title),
                body = stringResource(R.string.library_songs_empty_body),
                actionLabel = stringResource(R.string.action_refresh),
                onAction = onRefresh,
            )
        }
    }
}

@Composable
private fun LibraryHome(
    state: LibraryUiState,
    debugTracks: List<Track>,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    text = stringResource(
                        R.string.library_summary,
                        pluralStringResource(
                            R.plurals.library_song_count,
                            state.songs.size,
                            state.songs.size,
                        ),
                        pluralStringResource(
                            R.plurals.library_album_count,
                            state.albums.size,
                            state.albums.size,
                        ),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.home_recent_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(onClick = { onPlayTracks(state.recent, 0) }) {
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
        itemsIndexed(state.recent, key = { _, track -> track.id }) { index, track ->
            LibraryTrackRow(
                track = track,
                onClick = { onPlayTracks(state.recent, index) },
                onToggleFavorite = { onToggleFavorite(track) },
                onAddToPlaylist = onAddToPlaylist,
            )
        }
        if (debugTracks.isNotEmpty()) {
            item {
                DebugSection(
                    tracks = debugTracks,
                    onPlayTracks = onPlayTracks,
                )
            }
        }
    }
}

@Composable
private fun DebugHome(
    tracks: List<Track>,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            DebugSection(tracks = tracks, onPlayTracks = onPlayTracks)
        }
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            LibraryTrackRow(
                track = track,
                onClick = { onPlayTracks(tracks, index) },
                onToggleFavorite = {},
                showFavorite = false,
                onAddToPlaylist = onAddToPlaylist,
            )
        }
    }
}

@Composable
private fun DebugSection(
    tracks: List<Track>,
    onPlayTracks: (List<Track>, Int) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.home_debug_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.home_debug_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalButton(
            onClick = { onPlayTracks(tracks, 0) },
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Text(stringResource(R.string.home_debug_play_all))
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
private fun HomeScreenPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        HomeScreen(
            library = LibraryUiState(
                permissionGranted = true,
                songs = previewTracks,
                recent = previewTracks,
            ),
            debugTracks = emptyList(),
            onRequestPermission = {},
            onOpenAppSettings = {},
            onRefresh = {},
            onPlayTracks = { _, _ -> },
            onToggleFavorite = {},
            onAddToPlaylist = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomePermissionPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        HomeScreen(
            library = LibraryUiState(permissionGranted = false),
            debugTracks = emptyList(),
            onRequestPermission = {},
            onOpenAppSettings = {},
            onRefresh = {},
            onPlayTracks = { _, _ -> },
            onToggleFavorite = {},
            onAddToPlaylist = {},
        )
    }
}
