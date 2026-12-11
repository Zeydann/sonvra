@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.component.skeleton
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.domain.HomeAlbum
import app.sonvra.core.domain.HomeFeed
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.Track
import app.sonvra.core.domain.UpdateState
import app.sonvra.ui.art.ArtworkResolution
import app.sonvra.ui.components.ExpressiveActionSheet
import app.sonvra.ui.components.ExpressiveHeader
import app.sonvra.ui.components.ExpressiveMenuAction
import app.sonvra.ui.components.ExpressiveMoodTile
import app.sonvra.ui.components.TonalCircleAction
import app.sonvra.ui.components.UpdateAvailableCard
import app.sonvra.ui.library.LibraryPermissionPrompt
import app.sonvra.ui.library.LibraryUiState
import app.sonvra.ui.player.TrackArtwork

private const val RECENTS_ROWS = 4
private val HomeCardShape = RoundedCornerShape(20.dp)
private val HomeArtworkShape = RoundedCornerShape(14.dp)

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
    onToggleFavorite: (Track) -> Unit,
    onOpenAlbum: (HomeAlbum) -> Unit,
    onOpenMoodQuery: (String) -> Unit,
    onShowAll: () -> Unit,
    updateState: UpdateState = UpdateState(),
    onDismissUpdate: () -> Unit = {},
    onSkipUpdateVersion: (String) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveHeader(
            title = stringResource(R.string.app_name),
            leading = {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sonvra_mark),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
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

        val hasRemote = remember(feed.sections) { feed.sections.any { it.isRemote } }
        val showSkeleton = isRefreshing && !hasRemote
        val hasLocal = remember(feed.sections) {
            feed.sections.any {
                !it.isRemote && (it.type == HomeSectionType.RECENTS || it.type == HomeSectionType.NEW_IN_LIBRARY)
            }
        }


        val firstDenseRemoteId = remember(feed.sections) {
            feed.sections.firstOrNull {
                (it.type == HomeSectionType.AUTHENTICATED_HOME || it.type == HomeSectionType.PUBLIC_DISCOVERY) &&
                    it.tracks.size >= 8
            }?.id
        }

        val pullRefreshState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullRefreshState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = SonvraSpacing.Large),
            ) {
                val pendingRelease = updateState.available
                if (updateState.showHomeCard && pendingRelease != null) {
                    item(key = "update-notice", contentType = "update-notice") {
                        UpdateAvailableCard(
                            release = pendingRelease,
                            onDismiss = onDismissUpdate,
                            onSkipVersion = onSkipUpdateVersion,
                        )
                    }
                }
                item(key = "vibe-chips", contentType = "vibe-chips") {
                    VibeFilterRow(onMoodQuery = onOpenMoodQuery)
                }
                items(
                    items = feed.sections,
                    key = { it.id },
                    contentType = { it.type },
                ) { section ->
                    HomeSectionView(
                        section = section,
                        useQuickPicksPager = section.id == firstDenseRemoteId,
                        onPlayTracks = onPlayTracks,
                        onAddToPlaylist = onAddToPlaylist,
                        onToggleFavorite = onToggleFavorite,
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
    useQuickPicksPager: Boolean,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onOpenAlbum: (HomeAlbum) -> Unit,
    onMoodQuery: (String) -> Unit,
    onShowAll: () -> Unit,
    onRetry: () -> Unit,
) {
    when (section.type) {
        HomeSectionType.HERO -> if (section.tracks.isNotEmpty()) {
            HeroCarousel(section.tracks, onPlayTracks)
        }

        HomeSectionType.QUICK_PICKS -> if (section.tracks.isNotEmpty()) {
            val quickTracks = remember(section.tracks) { section.tracks.map { it.track } }
            SectionHeader(
                title = stringResource(
                    if (section.isAuthenticated) {
                        R.string.home_quick_picks_for_you
                    } else {
                        R.string.home_quick_picks_title
                    },
                ),
                actionLabel = stringResource(R.string.remote_album_play_all),
                onAction = { onPlayTracks(quickTracks, 0) },
            )
            RecentsPager(section.tracks, onPlayTracks, onAddToPlaylist, onToggleFavorite)
        }

        HomeSectionType.AUTHENTICATED_HOME -> {
            val heading = section.title?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.home_for_you_title)
            when {
                section.albums.isNotEmpty() -> {
                    SectionHeader(title = heading)
                    AlbumRow(section.albums, onOpenAlbum)
                }
                section.tracks.isNotEmpty() -> {
                    SectionHeader(title = heading)
                    if (useQuickPicksPager) {
                        RecentsPager(section.tracks, onPlayTracks, onAddToPlaylist, onToggleFavorite)
                    } else {
                        TrackCardRow(section.tracks, onPlayTracks)
                    }
                }
                else -> ShelfState(
                    title = heading,
                    section = section,
                    onRetry = onRetry,
                )
            }
        }

        HomeSectionType.PUBLIC_DISCOVERY -> {
            val heading = section.title?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.home_discovery_title)
            when {
                section.albums.isNotEmpty() -> {
                    SectionHeader(title = heading)
                    AlbumRow(section.albums, onOpenAlbum)
                }
                section.tracks.isNotEmpty() -> {
                    SectionHeader(title = heading)
                    if (useQuickPicksPager) {
                        RecentsPager(section.tracks, onPlayTracks, onAddToPlaylist, onToggleFavorite)
                    } else {
                        TrackCardRow(section.tracks, onPlayTracks)
                    }
                }
                else -> ShelfState(
                    title = heading,
                    section = section,
                    onRetry = onRetry,
                )
            }
        }

        HomeSectionType.RECENTS -> if (section.tracks.isNotEmpty()) {
            SectionHeader(title = stringResource(R.string.home_recents_title))
            RecentsPager(
                tracks = section.tracks,
                onPlayTracks = { _, index ->
                    val picked = section.tracks.getOrNull(index)?.track ?: return@RecentsPager
                    onPlayTracks(listOf(picked), 0)
                },
                onAddToPlaylist = onAddToPlaylist,
                onToggleFavorite = onToggleFavorite,
            )
        }

        HomeSectionType.ALBUMS -> if (section.albums.isNotEmpty()) {
            SectionHeader(title = stringResource(R.string.home_albums_title))
            AlbumRow(section.albums, onOpenAlbum)
        } else {
            ShelfState(
                title = stringResource(R.string.home_albums_title),
                section = section,
                onRetry = onRetry,
                albumCards = true,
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
            val mixTracks = remember(section.tracks) { section.tracks.map { it.track } }
            SectionHeader(
                title = stringResource(R.string.home_song_mixes_title),
                actionLabel = stringResource(R.string.remote_album_shuffle),
                onAction = { onPlayTracks(mixTracks.shuffled(), 0) },
            )
            TrackCardRow(section.tracks, onPlayTracks)
        } else {
            ShelfState(
                title = stringResource(R.string.home_song_mixes_title),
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
private fun VibeFilterRow(onMoodQuery: (String) -> Unit) {
    val vibes = remember {
        listOf(
            R.string.home_mood_chill to R.string.home_mood_chill_query,
            R.string.home_mood_energy to R.string.home_mood_energy_query,
            R.string.home_mood_focus to R.string.home_mood_focus_query,
            R.string.home_mood_workout to R.string.home_mood_workout_query,
            R.string.home_mood_romance to R.string.home_mood_romance_query,
            R.string.home_mood_sad to R.string.home_mood_sad_query,
            R.string.home_mood_party to R.string.home_mood_party_query,
            R.string.home_mood_sleep to R.string.home_mood_sleep_query,
        )
    }
    LazyRow(
        contentPadding = PaddingValues(
            horizontal = SonvraSpacing.Medium,
            vertical = SonvraSpacing.Small,
        ),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        items(items = vibes, key = { it.first }) { (labelRes, queryRes) ->
            val label = stringResource(labelRes)
            val query = stringResource(queryRes)
            Surface(
                shape = SonvraShapes.Pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .heightIn(min = SonvraSizes.TouchTarget)
                    .clip(SonvraShapes.Pill)
                    .clickable { onMoodQuery(query) },
            ) {
                Box(
                    modifier = Modifier.padding(
                        horizontal = SonvraSpacing.Medium,
                        vertical = SonvraSpacing.Small,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    skeleton: Boolean = false,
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
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier
                .weight(1f)
                .skeleton(skeleton, SonvraShapes.Small),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(
                onClick = onAction,
                shapes = ButtonDefaults.shapes(),
            ) { Text(actionLabel) }
        }
    }
}

@Composable
private fun ShelfState(
    title: String,
    section: HomeSection,
    onRetry: () -> Unit,
    albumCards: Boolean = false,
) {
    SectionHeader(title = title)
    if (section.loading) {
        if (albumCards) AlbumCardsSkeleton() else TrackCardsSkeleton()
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
    val heroSize = SonvraSizes.heroCardSize(LocalConfiguration.current.screenHeightDp.dp)
    HorizontalUncontainedCarousel(
        state = state,
        itemWidth = heroSize,
        modifier = Modifier
            .fillMaxWidth()
            .height(heroSize)
            .padding(top = SonvraSpacing.Small),
        itemSpacing = SonvraSpacing.Small,
        contentPadding = PaddingValues(horizontal = SonvraSpacing.Medium),
    ) { index ->
        HeroCard(
            track = domainTracks[index],
            size = heroSize,
            onClick = { onPlayTracks(domainTracks, index) },
        )
    }
}

@Composable
private fun HeroCard(
    track: Track,
    size: Dp,
    onClick: () -> Unit,
) {
    val startY = with(LocalDensity.current) {
        (size * 0.72f).toPx()
    }
    val surfaceColor = MaterialTheme.colorScheme.surface
    val scrimBrush = remember(startY, surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                surfaceColor.copy(alpha = 0.55f),
                surfaceColor.copy(alpha = 0.94f),
            ),
            startY = startY,
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(SonvraShapes.Hero)
            .clickable(onClick = onClick),
    ) {
        TrackArtwork(
            artworkUri = track.artworkUri,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            contentScale = ContentScale.Crop,
            contentDescription = "${track.title} by ${track.artist}",
            resolution = ArtworkResolution.Hero,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimBrush),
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
                maxLines = if (size < SonvraSizes.HeroCard) 1 else 2,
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
                .size(52.dp)
                .clip(MaterialShapes.Sunny.toShape())
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = stringResource(R.string.action_play),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun RecentsPager(
    tracks: List<HomeTrack>,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val domainTracks = remember(tracks) { tracks.map { it.track } }
    val pageSlices = remember(tracks) { tracks.chunked(RECENTS_ROWS) }
    val pagerState = rememberPagerState { pageSlices.size.coerceAtLeast(1) }
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(
            start = SonvraSpacing.Medium,
            end = SonvraSpacing.Medium,
        ),
        pageSpacing = SonvraSpacing.Medium,
        verticalAlignment = Alignment.Top,
    ) { page ->
        val start = page * RECENTS_ROWS
        val slice = pageSlices.getOrNull(page).orEmpty()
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
                    onToggleFavorite = onToggleFavorite,
                    shape = groupedItemShape(localIndex, slice.size),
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
    onToggleFavorite: (Track) -> Unit,
    shape: androidx.compose.ui.graphics.Shape = SonvraShapes.Card,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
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
        TrackOverflow(
            track = track,
            onAddToPlaylist = onAddToPlaylist,
            onToggleFavorite = onToggleFavorite,
        )
    }
}

@Composable
private fun TrackOverflow(
    track: Track,
    onAddToPlaylist: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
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
    if (open) {
        ExpressiveActionSheet(
            onDismiss = { open = false },
            title = track.title,
            subtitle = track.artist,
            actions = listOf(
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
                    onClick = { onToggleFavorite(track) },
                ),
                ExpressiveMenuAction(
                    label = stringResource(R.string.playlist_add_to),
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    onClick = { onAddToPlaylist(track) },
                ),
            ),
        )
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
        itemsIndexed(
            items = domainTracks,
            key = { _, track -> track.id },
            contentType = { _, _ -> "track" },
        ) { index, track ->
            TrackCard(track = track, onClick = { onPlayTracks(domainTracks, index) })
        }
    }
}

@Composable
private fun TrackCard(track: Track, onClick: () -> Unit, skeleton: Boolean = false) {
    Column(
        modifier = Modifier
            .width(SonvraSizes.TrackCardWidth)
            .clip(HomeCardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(SonvraSpacing.Small),
    ) {
        TrackArtwork(
            artworkUri = track.artworkUri,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .skeleton(skeleton, SonvraShapes.Small),
            shape = HomeArtworkShape,
            contentDescription = "${track.title} by ${track.artist}",
            resolution = ArtworkResolution.Card,
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
        )
    }
}

@Composable
private fun AlbumRow(albums: List<HomeAlbum>, onOpenAlbum: (HomeAlbum) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = SonvraSpacing.Medium),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        items(
            items = albums,
            key = { it.id },
            contentType = { "album" },
        ) { album ->
            AlbumCard(album = album, onClick = { onOpenAlbum(album) })
        }
    }
}

@Composable
private fun AlbumCard(album: HomeAlbum, onClick: () -> Unit, skeleton: Boolean = false) {
    Column(
        modifier = Modifier
            .width(SonvraSizes.AlbumCardWidth)
            .clip(HomeCardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(SonvraSpacing.Small),
    ) {
        TrackArtwork(
            artworkUri = album.artworkUri,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .skeleton(skeleton, SonvraShapes.Small),
            shape = HomeArtworkShape,
            contentDescription = "${album.title} by ${album.artist}",
            resolution = ArtworkResolution.Card,
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
        )
        Text(
            text = album.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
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
                    val tileIndex = rowIndex * 2 + columnIndex
                    val palette = moodPalette(tileIndex)
                    val query = stringResource(tile.queryRes)
                    ExpressiveMoodTile(
                        title = stringResource(tile.titleRes),
                        icon = tile.icon,
                        containerColor = palette.first,
                        contentColor = palette.second,
                        onClick = { onMoodQuery(query) },
                        badgeIndex = tileIndex,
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
        SectionHeader(
            title = stringResource(R.string.home_recents_title),
            skeleton = true,
        )
        TrackCardsSkeleton()
    }
}

/** Real cards with dummy data; the skeleton modifier paints over the text. */
@Composable
private fun TrackCardsSkeleton() {
    LazyRow(
        contentPadding = PaddingValues(horizontal = SonvraSpacing.Medium),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        userScrollEnabled = false,
    ) {
        items(skeletonTracks, key = { it.id }) { track ->
            TrackCard(track = track, onClick = {}, skeleton = true)
        }
    }
}

@Composable
private fun AlbumCardsSkeleton() {
    LazyRow(
        contentPadding = PaddingValues(horizontal = SonvraSpacing.Medium),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        userScrollEnabled = false,
    ) {
        items(skeletonAlbums, key = { it.id }) { album ->
            AlbumCard(album = album, onClick = {}, skeleton = true)
        }
    }
}

private val skeletonTracks = List(3) { index ->
    Track(
        id = "skeleton-$index",
        title = "Placeholder track",
        artist = "Placeholder artist",
    )
}

private val skeletonAlbums = List(3) { index ->
    HomeAlbum(
        id = "skeleton-$index",
        sourceId = "skeleton",
        title = "Placeholder album",
        artist = "Placeholder artist",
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
            onToggleFavorite = {},
            onOpenAlbum = {},
            onOpenMoodQuery = {},
            onShowAll = {},
        )
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun HomePermissionPreview() {    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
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
            onToggleFavorite = {},
            onOpenAlbum = {},
            onOpenMoodQuery = {},
            onShowAll = {},
        )
    }
}

@Preview(showBackground = true, heightDp = 360)
@Composable
private fun HomeSkeletonPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        Column {
            SkeletonShelf()
        }
    }
}

@Composable
private fun HomeAuthenticatedPreviewContent(dark: Boolean) {
    SonvraTheme(darkTheme = dark, dynamicColor = false, amoled = false) {
        HomeScreen(
            feed = HomeFeed(
                sections = listOf(
                    HomeSection(
                        id = "hero",
                        type = HomeSectionType.HERO,
                        tracks = previewTracks.map { HomeTrack(it) },
                    ),
                    HomeSection(
                        id = "auth:0",
                        type = HomeSectionType.AUTHENTICATED_HOME,
                        title = "Quick picks",
                        tracks = previewTracks.map { HomeTrack(it) },
                        isRemote = true,
                        isAuthenticated = true,
                    ),
                    HomeSection(
                        id = "discovery:0",
                        type = HomeSectionType.PUBLIC_DISCOVERY,
                        title = "Trending songs",
                        tracks = previewTracks.map { HomeTrack(it) },
                        isRemote = true,
                        isAuthenticated = false,
                    ),
                    HomeSection(
                        id = "auth:error",
                        type = HomeSectionType.AUTHENTICATED_HOME,
                        title = "Listen again",
                        isRemote = true,
                        isAuthenticated = true,
                        error = true,
                    ),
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
            onToggleFavorite = {},
            onOpenAlbum = {},
            onOpenMoodQuery = {},
            onShowAll = {},
        )
    }
}

@Preview(name = "Authenticated Home light", showBackground = true, heightDp = 960)
@Composable
private fun HomeAuthenticatedLightPreview() {
    HomeAuthenticatedPreviewContent(dark = false)
}

@Preview(name = "Authenticated Home dark", showBackground = true, heightDp = 960)
@Composable
private fun HomeAuthenticatedDarkPreview() {
    HomeAuthenticatedPreviewContent(dark = true)
}

@Preview(name = "Authenticated Home 200%", showBackground = true, heightDp = 960, fontScale = 2f)
@Composable
private fun HomeAuthenticatedLargeFontPreview() {
    HomeAuthenticatedPreviewContent(dark = false)
}
