package app.sonvra.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.HomeAlbum
import app.sonvra.core.domain.HomeFeed
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.Track
import app.sonvra.ui.components.ExpressiveHeader
import app.sonvra.ui.components.ExpressiveMoodTile
import app.sonvra.ui.components.TonalCircleAction
import app.sonvra.ui.library.LibraryPermissionPrompt
import app.sonvra.ui.library.LibraryUiState
import app.sonvra.ui.player.TrackArtwork
import kotlin.math.ceil

private const val RECENTS_ROWS = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feed: HomeFeed,
    isRefreshing: Boolean,
    refreshFailed: Boolean,
    library: LibraryUiState,
    debugTracks: List<Track>,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenAlbum: (HomeAlbum) -> Unit,
    onOpenMoodQuery: (String) -> Unit,
    onShowAll: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveHeader(
            title = stringResource(R.string.app_name),
            leading = {
                Icon(
                    painter = painterResource(R.drawable.ic_sonvra_mark),
                    contentDescription = null,
                    modifier = Modifier.size(SonvraSizes.ExtraSmall),
                )
            },
            trailing = {
                TonalCircleAction(
                    icon = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                    onClick = onRefresh,
                )
            },
        )
        if (!library.permissionGranted) {
            PermissionBanner(
                onRequestPermission = onRequestPermission,
                onOpenAppSettings = onOpenAppSettings,
            )
        }
        if (refreshFailed) {
            RemoteErrorBanner(onRetry = onRefresh)
        }
        if (library.error != null) {
            RemoteErrorBanner(onRetry = onRefresh)
        }

        val hasRemote = feed.sections.any { it.isRemote }
        val showSkeleton = isRefreshing && !hasRemote
        val hasLocal = feed.sections.any {
            !it.isRemote && (it.type == HomeSectionType.RECENTS || it.type == HomeSectionType.NEW_IN_LIBRARY)
        }


        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = SonvraSpacing.Large),
            ) {
                items(feed.sections, key = { it.id }) { section ->
                    HomeSectionView(
                        section = section,
                        onPlayTracks = onPlayTracks,
                        onAddToPlaylist = onAddToPlaylist,
                        onOpenAlbum = onOpenAlbum,
                        onMoodQuery = onOpenMoodQuery,
                        onShowAll = onShowAll,
                        onRetry = onRefresh,
                    )
                }
                if (showSkeleton) {
                    item(key = "skeleton") { SkeletonShelf() }
                }
                if (!hasLocal && !hasRemote && !isRefreshing) {
                    item(key = "empty") {
                        EmptyHome(onRefresh = onRefresh)
                    }
                }
                if (debugTracks.isNotEmpty()) {
                    item(key = "debug") {
                        DebugSection(
                            tracks = debugTracks,
                            onPlayTracks = onPlayTracks,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSectionView(
    section: HomeSection,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenAlbum: (HomeAlbum) -> Unit,
    onMoodQuery: (String) -> Unit,
    onShowAll: () -> Unit,
    onRetry: () -> Unit,
) {
    when (section.type) {
        HomeSectionType.HERO -> if (section.tracks.isNotEmpty()) {
            HeroCarousel(section.tracks, onPlayTracks)
        }

        HomeSectionType.RECENTS -> if (section.tracks.isNotEmpty()) {
            SectionHeader(title = stringResource(R.string.home_recents_title))
            RecentsPager(section.tracks, onPlayTracks, onAddToPlaylist)
        }

        HomeSectionType.ALBUMS -> if (section.albums.isNotEmpty()) {
            SectionHeader(title = stringResource(R.string.home_albums_title))
            AlbumRow(section.albums, onOpenAlbum)
        } else {
            ShelfState(
                title = stringResource(R.string.home_albums_title),
                section = section,
                onRetry = onRetry,
            )
        }

        HomeSectionType.FROM_ARTIST -> if (section.tracks.isNotEmpty()) {
            SectionHeader(
                title = stringResource(
                    R.string.home_from_artist,
                    section.artistName.orEmpty(),
                ),
            )
            TrackCardRow(section.tracks, onPlayTracks)
        } else {
            ShelfState(
                title = stringResource(R.string.home_from_your_artists),
                section = section,
                onRetry = onRetry,
            )
        }

        HomeSectionType.BECAUSE_YOU_LISTENED -> if (section.tracks.isNotEmpty()) {
            SectionHeader(title = stringResource(R.string.home_because_title))
            TrackCardRow(section.tracks, onPlayTracks)
        } else {
            ShelfState(
                title = stringResource(R.string.home_because_title),
                section = section,
                onRetry = onRetry,
            )
        }

        HomeSectionType.MOODS -> MoodsSection(
            onMoodQuery = onMoodQuery,
            onShowAll = onShowAll,
        )

        HomeSectionType.NEW_IN_LIBRARY -> if (section.tracks.isNotEmpty()) {
            SectionHeader(title = stringResource(R.string.home_new_title))
            TrackCardRow(section.tracks, onPlayTracks)
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = SonvraSpacing.Medium,
                end = SonvraSpacing.Small,
                top = SonvraSpacing.Large,
                bottom = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun ShelfState(
    title: String,
    section: HomeSection,
    onRetry: () -> Unit,
) {
    SectionHeader(title = title)
    if (section.loading) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SonvraSpacing.Medium),
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            repeat(3) {
                Column(modifier = Modifier.width(SonvraSizes.TrackCardWidth)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(SonvraShapes.Card)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                    Spacer(Modifier.height(SonvraSpacing.Small))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(SonvraSpacing.Small)
                            .clip(SonvraShapes.Small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                }
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SonvraSpacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.home_shelf_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun HeroCarousel(
    tracks: List<HomeTrack>,
    onPlayTracks: (List<Track>, Int) -> Unit,
) {
    val domainTracks = remember(tracks) { tracks.map { it.track } }
    val state = rememberCarouselState { domainTracks.size }
    HorizontalUncontainedCarousel(
        state = state,
        itemWidth = SonvraSizes.HeroCard,
        modifier = Modifier
            .fillMaxWidth()
            .height(SonvraSizes.HeroCard)
            .padding(top = SonvraSpacing.Small),
        itemSpacing = SonvraSpacing.Small,
        contentPadding = PaddingValues(horizontal = SonvraSpacing.Medium),
    ) { index ->
        HeroCard(
            track = domainTracks[index],
            shape = heroShape(index),
            rotated = index % 3 == 2,
            onClick = { onPlayTracks(domainTracks, index) },
        )
    }
}

/** Alternating silhouettes: rounded square, circle, tilted stadium. */
private fun heroShape(index: Int): Shape = when (index % 3) {
    0 -> SonvraShapes.Tile
    1 -> SonvraShapes.Pill
    else -> SonvraShapes.Stadium
}

@Composable
private fun HeroCard(
    track: Track,
    shape: Shape,
    rotated: Boolean,
    onClick: () -> Unit,
) {
    val startY = with(LocalDensity.current) {
        (SonvraSizes.HeroCard * 0.72f).toPx()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { rotationZ = if (rotated) -8f else 0f }
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        TrackArtwork(
            artworkUri = track.artworkUri,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            contentScale = ContentScale.Crop,
            contentDescription = "${track.title} by ${track.artist}",
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        ),
                        startY = startY,
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.82f)
                .padding(SonvraSpacing.Large),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(SonvraSpacing.Medium)
                .size(SonvraSizes.Medium)
                .clip(SonvraShapes.Pill)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = stringResource(R.string.action_play),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun RecentsPager(
    tracks: List<HomeTrack>,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    val domainTracks = remember(tracks) { tracks.map { it.track } }
    val pages = ceil(tracks.size.toFloat() / RECENTS_ROWS).toInt().coerceAtLeast(1)
    val pagerState = rememberPagerState { pages }
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(
            start = SonvraSpacing.Medium,
            end = SonvraSizes.Medium,
        ),
        pageSpacing = SonvraSpacing.Small,
    ) { page ->
        val start = page * RECENTS_ROWS
        val slice = tracks.drop(start).take(RECENTS_ROWS)
        // Height follows the rows this page actually has; the pager itself is
        // as tall as its tallest page, so a short page never pads every shelf.
        Column(modifier = Modifier.fillMaxWidth()) {
            slice.forEachIndexed { localIndex, item ->
                RecentCell(
                    track = item.track,
                    index = start + localIndex,
                    onPlayTracks = onPlayTracks,
                    tracks = domainTracks,
                    onAddToPlaylist = onAddToPlaylist,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = SonvraSpacing.Hairline),
                )
            }
        }
    }
}

@Composable
private fun RecentCell(
    track: Track,
    index: Int,
    tracks: List<Track>,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(SonvraShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable { onPlayTracks(tracks, index) }
            .padding(SonvraSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = track.artworkUri,
            modifier = Modifier.size(SonvraSizes.Large),
            shape = SonvraShapes.Small,
        )
        Spacer(Modifier.width(SonvraSpacing.Small))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TrackOverflow(track = track, onAddToPlaylist = onAddToPlaylist)
    }
}

@Composable
private fun TrackOverflow(track: Track, onAddToPlaylist: (Track) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.size(SonvraSizes.TouchTarget),
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.track_more_actions),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.playlist_add_to)) },
                leadingIcon = {
                    Icon(Icons.Filled.PlaylistAdd, contentDescription = null)
                },
                onClick = {
                    open = false
                    onAddToPlaylist(track)
                },
            )
        }
    }
}

@Composable
private fun TrackCardRow(
    tracks: List<HomeTrack>,
    onPlayTracks: (List<Track>, Int) -> Unit,
) {
    val domainTracks = remember(tracks) { tracks.map { it.track } }
    LazyRow(
        contentPadding = PaddingValues(horizontal = SonvraSpacing.Medium),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        itemsIndexed(domainTracks, key = { _, track -> track.id }) { index, track ->
            TrackCard(track = track, onClick = { onPlayTracks(domainTracks, index) })
        }
    }
}

@Composable
private fun TrackCard(track: Track, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(SonvraSizes.TrackCardWidth)
            .clip(SonvraShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(SonvraSpacing.Small),
    ) {
        TrackArtwork(
            artworkUri = track.artworkUri,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = SonvraShapes.Small,
            contentDescription = "${track.title} by ${track.artist}",
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AlbumRow(albums: List<HomeAlbum>, onOpenAlbum: (HomeAlbum) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = SonvraSpacing.Medium),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        items(albums, key = { it.id }) { album ->
            AlbumCard(album = album, onClick = { onOpenAlbum(album) })
        }
    }
}

@Composable
private fun AlbumCard(album: HomeAlbum, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(SonvraSizes.AlbumCardWidth)
            .clip(SonvraShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(SonvraSpacing.Small),
    ) {
        TrackArtwork(
            artworkUri = album.artworkUri,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = SonvraShapes.Small,
            contentDescription = "${album.title} by ${album.artist}",
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = album.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val release = album.releaseType
        if (!release.isNullOrBlank()) {
            Text(
                text = release,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MoodsSection(
    onMoodQuery: (String) -> Unit,
    onShowAll: () -> Unit,
) {
    SectionHeader(
        title = stringResource(R.string.home_mood_title),
        actionLabel = stringResource(R.string.home_show_all),
        onAction = onShowAll,
    )
    Column(
        modifier = Modifier.padding(horizontal = SonvraSpacing.Medium),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        MoodCatalog.tiles.chunked(2).forEachIndexed { rowIndex, rowTiles ->
            Row(horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small)) {
                rowTiles.forEachIndexed { columnIndex, tile ->
                    val palette = moodPalette(rowIndex * 2 + columnIndex)
                    val query = stringResource(tile.queryRes)
                    ExpressiveMoodTile(
                        title = stringResource(tile.titleRes),
                        icon = tile.icon,
                        containerColor = palette.first,
                        contentColor = palette.second,
                        onClick = { onMoodQuery(query) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun moodPalette(index: Int): Pair<Color, Color> = when (index % 3) {
    0 -> MaterialTheme.colorScheme.primaryContainer to
        MaterialTheme.colorScheme.onPrimaryContainer
    1 -> MaterialTheme.colorScheme.secondaryContainer to
        MaterialTheme.colorScheme.onSecondaryContainer
    else -> MaterialTheme.colorScheme.tertiaryContainer to
        MaterialTheme.colorScheme.onTertiaryContainer
}

@Composable
private fun SkeletonShelf() {
    Column(modifier = Modifier.padding(top = SonvraSpacing.Large)) {
        SkeletonBox(
            modifier = Modifier
                .padding(start = SonvraSpacing.Medium, bottom = SonvraSpacing.Small)
                .width(SonvraSizes.TrackCardWidth)
                .height(SonvraSpacing.Large),
        )
        Row(
            modifier = Modifier.padding(horizontal = SonvraSpacing.Medium),
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            repeat(3) {
                Column(modifier = Modifier.width(SonvraSizes.TrackCardWidth)) {
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                    )
                    Spacer(Modifier.height(SonvraSpacing.Small))
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(SonvraSpacing.Medium),
                    )
                    Spacer(Modifier.height(SonvraSpacing.ExtraSmall))
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.5f)
                            .height(SonvraSpacing.Small),
                    )
                }
            }
        }
    }
}

@Composable
private fun SkeletonBox(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(SonvraShapes.Small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

@Composable
private fun PermissionBanner(
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.ExtraSmall,
            ),
        shape = SonvraShapes.Card,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SonvraSpacing.Medium,
                    vertical = SonvraSpacing.Medium,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.library_permission_title),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = onRequestPermission) {
                Text(stringResource(R.string.library_permission_action))
            }
            TextButton(onClick = onOpenAppSettings) {
                Text(stringResource(R.string.library_permission_settings))
            }
        }
    }
}

@Composable
private fun RemoteErrorBanner(onRetry: () -> Unit) {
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
            text = stringResource(R.string.home_remote_error),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}

@Composable
private fun EmptyHome(onRefresh: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = SonvraSpacing.ExtraLarge,
                vertical = SonvraSpacing.Large,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = stringResource(R.string.home_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(SonvraSpacing.Medium))
        FilledTonalButton(onClick = onRefresh) {
            Text(stringResource(R.string.action_refresh))
        }
    }
}

@Composable
private fun DebugSection(
    tracks: List<Track>,
    onPlayTracks: (List<Track>, Int) -> Unit,
) {
    Column(
        modifier = Modifier.padding(
            horizontal = SonvraSpacing.Medium,
            vertical = SonvraSpacing.Small,
        ),
    ) {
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
            modifier = Modifier.padding(top = SonvraSpacing.Small),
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

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun HomeScreenPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        HomeScreen(
            feed = HomeFeed(
                sections = listOf(
                    HomeSection(
                        id = "hero",
                        type = HomeSectionType.HERO,
                        tracks = previewTracks.map { HomeTrack(it) },
                    ),
                    HomeSection(
                        id = "recents",
                        type = HomeSectionType.RECENTS,
                        tracks = previewTracks.map { HomeTrack(it) },
                    ),
                    HomeSection(id = "moods", type = HomeSectionType.MOODS),
                ),
            ),
            isRefreshing = false,
            refreshFailed = false,
            library = LibraryUiState(permissionGranted = true, songs = previewTracks),
            debugTracks = emptyList(),
            onRequestPermission = {},
            onOpenAppSettings = {},
            onRefresh = {},
            onPlayTracks = { _, _ -> },
            onAddToPlaylist = {},
            onOpenAlbum = {},
            onOpenMoodQuery = {},
            onShowAll = {},
        )
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun HomePermissionPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        HomeScreen(
            feed = HomeFeed(
                sections = listOf(HomeSection(id = "moods", type = HomeSectionType.MOODS)),
            ),
            isRefreshing = false,
            refreshFailed = false,
            library = LibraryUiState(permissionGranted = false),
            debugTracks = emptyList(),
            onRequestPermission = {},
            onOpenAppSettings = {},
            onRefresh = {},
            onPlayTracks = { _, _ -> },
            onAddToPlaylist = {},
            onOpenAlbum = {},
            onOpenMoodQuery = {},
            onShowAll = {},
        )
    }
}
