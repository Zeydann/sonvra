package app.sonvra.ui.search

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.sonvra.core.domain.SourceSearchGroup
import app.sonvra.core.domain.Track
import app.sonvra.ui.components.ExpressiveHeader
import app.sonvra.ui.components.PillTabRow
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.library.AlbumGridCard
import app.sonvra.ui.library.ArtistListRow
import app.sonvra.ui.library.LibraryMessage
import app.sonvra.ui.library.LibraryTrackRow
import app.sonvra.ui.library.SearchUiState

private enum class SearchTab(@param:StringRes val labelRes: Int) {
    SONGS(R.string.filter_songs),
    ALBUMS(R.string.filter_albums),
    ARTISTS(R.string.filter_artists),
    PLAYLISTS(R.string.filter_playlists),
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    loadingTrack: Track?,
    permissionGranted: Boolean,
    onQueryChange: (String) -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    var query by rememberSaveable { mutableStateOf(state.query) }
    var tab by rememberSaveable { mutableStateOf(SearchTab.SONGS) }

    // Home mood tiles set the query before navigating here; mirror it into the
    // local text field without fighting the user while they type.
    LaunchedEffect(state.query) {
        if (query != state.query) query = state.query
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveHeader(title = stringResource(R.string.nav_search))

        if (!permissionGranted) {
            Text(
                text = stringResource(R.string.search_permission_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    horizontal = SonvraSpacing.Large,
                    vertical = SonvraSpacing.ExtraSmall,
                ),
            )
        }

        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                onQueryChange(it)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = SonvraSpacing.Medium,
                    end = SonvraSpacing.Medium,
                    top = SonvraSpacing.Small,
                ),
            placeholder = { Text(stringResource(R.string.search_placeholder)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                )
            },
            singleLine = true,
            shape = SonvraShapes.Pill,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        )

        if (query.isBlank()) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                LibraryMessage(
                    title = stringResource(R.string.search_prompt_title),
                    body = stringResource(R.string.search_prompt_body),
                )
            }
            return@Column
        }

        PillTabRow(
            labels = SearchTab.entries.map { stringResource(it.labelRes) },
            selectedIndex = SearchTab.entries.indexOf(tab),
            onSelect = { index -> tab = SearchTab.entries[index] },
        )

        if (state.isEmpty && !state.searching) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                LibraryMessage(
                    title = stringResource(R.string.search_no_results_title),
                    body = stringResource(R.string.search_no_results_body, query.trim()),
                )
            }
            return@Column
        }

        Box(modifier = Modifier.weight(1f)) {
            when (tab) {
                SearchTab.SONGS -> SearchSongList(
                    tracks = state.songs,
                    remote = state.remote,
                    loadingTrack = loadingTrack,
                    searching = state.searching,
                    onPlayTracks = onPlayTracks,
                    onToggleFavorite = onToggleFavorite,
                    onAddToPlaylist = onAddToPlaylist,
                    downloads = downloads,
                )

                SearchTab.ALBUMS -> SearchAlbumGrid(
                    albums = state.albums,
                    onOpenAlbum = onOpenAlbum,
                )

                SearchTab.ARTISTS -> SearchArtistList(
                    artists = state.artists,
                    onOpenArtist = onOpenArtist,
                )

                SearchTab.PLAYLISTS -> LibraryMessage(
                    title = stringResource(R.string.library_playlists_empty_title),
                    body = stringResource(R.string.library_playlists_empty_body),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
private fun SearchSongList(
    tracks: List<Track>,
    remote: List<SourceSearchGroup>,
    loadingTrack: Track?,
    searching: Boolean,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val remoteTracks = remote.filter { it.tracks.isNotEmpty() }
    if (searching && tracks.isEmpty() && remoteTracks.isEmpty()) {
        SearchResultSkeleton()
        return
    }
    if (tracks.isEmpty() && remoteTracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.search_no_results_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                onClick = { onPlayTracks(listOf(track), 0) },
                onToggleFavorite = { onToggleFavorite(track) },
                onAddToPlaylist = onAddToPlaylist,
                downloadStatus = download.status,
                downloadAction = download.menuAction,
                onDownloadAction = { action -> downloads.onAction(track, action) },
                loading = loadingTrack.matches(track),
            )
        }
        remoteTracks.forEach { group ->
            item(key = "header:${group.sourceId}") {
                Text(
                    text = group.sourceName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        start = SonvraSpacing.Small,
                        top = SonvraSpacing.Medium,
                        bottom = SonvraSpacing.ExtraSmall,
                    ),
                )
            }
            itemsIndexed(
                items = group.tracks,
                key = { index, track -> "${group.sourceId}:${track.id}:$index" },
                contentType = { _, _ -> "remote_track" },
            ) { index, track ->
                val download = downloads.stateOf(track)
                LibraryTrackRow(
                    track = track,
                    shape = groupedItemShape(index, group.tracks.size),
                    onClick = { onPlayTracks(listOf(track), 0) },
                    onToggleFavorite = {},
                    showFavorite = false,
                    onAddToPlaylist = onAddToPlaylist,
                    sourceLabel = group.sourceName,
                    downloadStatus = download.status,
                    downloadAction = download.menuAction,
                    onDownloadAction = { action -> downloads.onAction(track, action) },
                    loading = loadingTrack.matches(track),
                )
            }
        }
        remote.filter { it.tracks.isEmpty() && it.error != null }.forEach { group ->
            item(key = "error:${group.sourceId}") {
                Text(
                    text = stringResource(R.string.search_source_failed, group.sourceName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = SonvraSpacing.Medium,
                        vertical = SonvraSpacing.ExtraSmall,
                    ),
                )
            }
        }
    }
}

/**
 * Result-shaped loading state: eight real rows with dummy data, painted over
 * by the skeleton modifier. It appears as soon as a query is entered, so the
 * list never flashes "no results" while the sources are still working.
 */
@Composable
private fun SearchResultSkeleton() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = SonvraSpacing.Small,
            end = SonvraSpacing.Small,
            top = SonvraSpacing.ExtraSmall,
            bottom = SonvraSpacing.Medium,
        ),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        userScrollEnabled = false,
    ) {
        items(skeletonSearchTracks, key = { it.id }) { track ->
            LibraryTrackRow(
                track = track,
                onClick = {},
                onToggleFavorite = {},
                skeleton = true,
            )
        }
    }
}

private val skeletonSearchTracks = List(8) { index ->
    Track(
        id = "search-skeleton-$index",
        title = "Placeholder result",
        artist = "Placeholder artist",
    )
}

@Composable
private fun SearchAlbumGrid(
    albums: List<Album>,
    onOpenAlbum: (Album) -> Unit,
) {
    if (albums.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.search_no_results_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun SearchArtistList(
    artists: List<Artist>,
    onOpenArtist: (Artist) -> Unit,
) {
    if (artists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.search_no_results_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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

private val previewTrack = Track(
    id = "1",
    title = "Aurora Drift",
    artist = "Sonvra Test Tones",
    album = "Debug Sessions",
    durationMs = 24_000L,
)

private fun Track?.matches(track: Track): Boolean =
    this != null && sourceId == track.sourceId && id == track.id

@Preview(showBackground = true)
@Composable
private fun SearchScreenPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        SearchScreen(
            state = SearchUiState(
                query = "aurora",
                songs = listOf(previewTrack),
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
            permissionGranted = true,
            loadingTrack = null,
            onQueryChange = {},
            onPlayTracks = { _, _ -> },
            onToggleFavorite = {},
            onOpenAlbum = {},
            onOpenArtist = {},
            onAddToPlaylist = {},
        )
    }
}
