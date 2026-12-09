@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.sonvra.R
import app.sonvra.core.designsystem.component.skeleton
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.ResyncMode
import app.sonvra.core.domain.Track
import app.sonvra.core.domain.YouTubeWebSessionState
import app.sonvra.core.playback.QueueDrag
import app.sonvra.ui.components.ExpressiveActionSheet
import app.sonvra.ui.components.ExpressiveMenuAction
import app.sonvra.ui.components.ExpressiveTopBar
import app.sonvra.ui.components.TonalCircleAction
import app.sonvra.ui.downloads.DownloadAction
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.downloads.downloadActionIcon
import app.sonvra.ui.downloads.downloadActionLabel
import app.sonvra.ui.downloads.downloadStatusIcon
import app.sonvra.ui.downloads.downloadStatusLabel
import app.sonvra.ui.downloads.showsDownloadIndicator
import app.sonvra.ui.player.TrackArtwork

@Composable
fun PlaylistsTabContent(
    playlists: List<Playlist>,
    recentlyDeleted: DeletedPlaylist?,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (Playlist, String) -> Unit,
    onDelete: (Playlist) -> Unit,
    onUndoDelete: () -> Unit,
    onDismissUndo: () -> Unit,
    onImport: () -> Unit,
    ytMusicState: YouTubeMusicPlaylistsUiState = YouTubeMusicPlaylistsUiState(),
    onLoadYtMusic: () -> Unit = {},
    onRefreshYtMusic: () -> Unit = {},
    onImportYtMusicPlaylist: (RemotePlaylistSummary) -> Unit = {},
    onSignInYtMusic: () -> Unit = {},
) {
    var dialog by remember { mutableStateOf<PlaylistNameDialog?>(null) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val deletedMessage = recentlyDeleted?.let {
        stringResource(R.string.playlist_deleted_named, it.name)
    }
    val undoLabel = stringResource(R.string.action_undo)

    LaunchedEffect(ytMusicState.sessionState, ytMusicState.ytMusicEnabled) {
        if (ytMusicState.ytMusicEnabled && ytMusicState.sessionState is YouTubeWebSessionState.SignedIn) {
            onLoadYtMusic()
        }
    }

    if (recentlyDeleted != null && deletedMessage != null) {
        LaunchedEffect(recentlyDeleted) {
            val result = snackbarHostState.showSnackbar(
                message = deletedMessage,
                actionLabel = undoLabel,
            )
            if (result == SnackbarResult.ActionPerformed) onUndoDelete() else onDismissUndo()
        }
    }

    val showYtMusicSection = ytMusicState.ytMusicEnabled &&
        ytMusicState.sessionState != YouTubeWebSessionState.SignedOut

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = SonvraSpacing.Small,
                        vertical = SonvraSpacing.Small,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.playlist_count,
                        playlists.size,
                        playlists.size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = { dialog = PlaylistNameDialog.Create },
                    shape = SonvraShapes.Stadium,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(SonvraSpacing.Small))
                    Text(stringResource(R.string.playlists_new))
                }
                Spacer(Modifier.width(SonvraSpacing.Small))
                TonalCircleAction(
                    icon = Icons.Filled.Download,
                    contentDescription = stringResource(R.string.youtube_import_title),
                    onClick = onImport,
                )
            }

            if (playlists.isEmpty() && !showYtMusicSection) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LibraryMessage(
                        title = stringResource(R.string.library_playlists_empty_title),
                        body = stringResource(R.string.library_playlists_empty_body),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = SonvraSpacing.Small,
                        end = SonvraSpacing.Small,
                        bottom = SonvraSpacing.Medium,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
                ) {
                    if (playlists.isEmpty()) {
                        item(key = "local-empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = SonvraSpacing.Medium),
                                contentAlignment = Alignment.Center,
                            ) {
                                LibraryMessage(
                                    title = stringResource(R.string.library_playlists_empty_title),
                                    body = stringResource(R.string.library_playlists_empty_body),
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = playlists,
                            key = { _, playlist -> playlist.id },
                            contentType = { _, _ -> "playlist" },
                        ) { index, playlist ->
                            PlaylistRow(
                                playlist = playlist,
                                shape = groupedItemShape(index, playlists.size),
                                onClick = { onOpenPlaylist(playlist) },
                                onRename = { renameTarget = playlist },
                                onDelete = { onDelete(playlist) },
                            )
                        }
                    }

                    if (showYtMusicSection) {
                        item(key = "ytmusic-header") {
                            YouTubeMusicSectionHeader(
                                showRefresh = ytMusicState.sessionState is YouTubeWebSessionState.SignedIn &&
                                    !ytMusicState.loading,
                                onRefresh = onRefreshYtMusic,
                            )
                        }
                        when (ytMusicState.sessionState) {
                            YouTubeWebSessionState.NeedsReauth -> {
                                item(key = "ytmusic-reauth") {
                                    YouTubeMusicStatusCard(
                                        title = stringResource(R.string.youtube_account_needs_reauth_title),
                                        body = stringResource(R.string.youtube_web_needs_reauth_body),
                                        actionLabel = stringResource(R.string.youtube_web_sign_in_action),
                                        onAction = onSignInYtMusic,
                                    )
                                }
                            }
                            YouTubeWebSessionState.Offline -> {
                                item(key = "ytmusic-offline") {
                                    YouTubeMusicStatusCard(
                                        title = stringResource(R.string.youtube_account_offline_title),
                                        body = stringResource(R.string.youtube_account_offline_body),
                                        actionLabel = stringResource(R.string.action_retry),
                                        onAction = onRefreshYtMusic,
                                    )
                                }
                            }
                            is YouTubeWebSessionState.SignedIn -> {
                                when {
                                    ytMusicState.loading -> {
                                        items(skeletonRemotePlaylists, key = { "skel-${it.id}" }) { summary ->
                                            YouTubeMusicPlaylistRow(
                                                summary = summary,
                                                onImport = {},
                                                skeleton = true,
                                            )
                                        }
                                    }
                                    ytMusicState.error != null -> {
                                        item(key = "ytmusic-error") {
                                            YouTubeMusicStatusCard(
                                                title = stringResource(R.string.library_ytmusic_section),
                                                body = stringResource(R.string.library_ytmusic_error),
                                                actionLabel = stringResource(R.string.action_retry),
                                                onAction = onRefreshYtMusic,
                                            )
                                        }
                                    }
                                    ytMusicState.playlists.isEmpty() -> {
                                        item(key = "ytmusic-empty") {
                                            Text(
                                                text = stringResource(R.string.library_ytmusic_empty),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(SonvraSpacing.Medium),
                                            )
                                        }
                                    }
                                    else -> {
                                        itemsIndexed(
                                            items = ytMusicState.playlists,
                                            key = { _, summary -> "ytm-${summary.id}" },
                                            contentType = { _, _ -> "ytm_playlist" },
                                        ) { index, summary ->
                                            YouTubeMusicPlaylistRow(
                                                summary = summary,
                                                shape = groupedItemShape(index, ytMusicState.playlists.size),
                                                onImport = { onImportYtMusicPlaylist(summary) },
                                            )
                                        }
                                    }
                                }
                            }
                            YouTubeWebSessionState.SignedOut -> Unit
                        }
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(SonvraSpacing.Medium),
        )
    }

    dialog?.let { mode ->
        PlaylistNameDialog(
            title = when (mode) {
                PlaylistNameDialog.Create -> stringResource(R.string.playlist_create_title)
                PlaylistNameDialog.Rename -> stringResource(R.string.playlist_rename_title)
            },
            confirmLabel = when (mode) {
                PlaylistNameDialog.Create -> stringResource(R.string.playlist_create_action)
                PlaylistNameDialog.Rename -> stringResource(R.string.playlist_save_action)
            },
            initial = renameTarget?.name.orEmpty(),
            onDismiss = {
                dialog = null
                renameTarget = null
            },
            onConfirm = { name ->
                when (mode) {
                    PlaylistNameDialog.Create -> onCreate(name)
                    PlaylistNameDialog.Rename -> renameTarget?.let { onRename(it, name) }
                }
                dialog = null
                renameTarget = null
            },
        )
    }
}

private enum class PlaylistNameDialog {
    Create,
    Rename,
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    shape: Shape = SonvraShapes.Card,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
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
        PlaylistCover(
            artworkUris = playlist.coverArtworkUris,
            modifier = Modifier.size(SonvraSizes.Large),
            cornerRadius = SonvraSizes.Small,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = playlistCountDuration(playlist),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.track_more_actions),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (menuOpen) {
            ExpressiveActionSheet(
                onDismiss = { menuOpen = false },
                title = playlist.name,
                subtitle = playlistCountDuration(playlist),
                actions = listOf(
                    ExpressiveMenuAction(
                        label = stringResource(R.string.playlist_rename),
                        icon = Icons.Filled.Edit,
                        onClick = onRename,
                    ),
                    ExpressiveMenuAction(
                        label = stringResource(R.string.playlist_delete),
                        icon = Icons.Filled.Delete,
                        destructive = true,
                        onClick = onDelete,
                    ),
                ),
            )
        }
    }
}

@Composable
private fun YouTubeMusicSectionHeader(
    showRefresh: Boolean,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = SonvraSpacing.Small,
                end = SonvraSpacing.Small,
                top = SonvraSpacing.Large,
                bottom = SonvraSpacing.ExtraSmall,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.library_ytmusic_section),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (showRefresh) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(SonvraSizes.TouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.library_ytmusic_read_only_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun YouTubeMusicPlaylistRow(
    summary: RemotePlaylistSummary,
    onImport: () -> Unit,
    shape: Shape = SonvraShapes.Card,
    skeleton: Boolean = false,
) {
    val importCd = stringResource(R.string.library_ytmusic_import_cd, summary.title)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SonvraSizes.Large)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = !skeleton, onClick = onImport)
            .padding(
                horizontal = SonvraSpacing.Small,
                vertical = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = summary.artworkUri,
            modifier = Modifier
                .size(SonvraSizes.Large)
                .skeleton(skeleton, SonvraShapes.Small),
            shape = SonvraShapes.Small,
            contentDescription = if (skeleton) null else summary.title,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = summary.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
            )
            if (summary.trackCount > 0 || skeleton) {
                Text(
                    text = pluralStringResource(
                        R.plurals.library_song_count,
                        summary.trackCount.coerceAtLeast(1),
                        summary.trackCount.coerceAtLeast(1),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
                )
            }
        }
        Spacer(Modifier.width(SonvraSpacing.Small))
        FilledTonalButton(
            onClick = onImport,
            enabled = !skeleton,
            modifier = Modifier
                .heightIn(min = SonvraSizes.TouchTarget)
                .skeleton(skeleton, SonvraShapes.Stadium)
                .semantics { contentDescription = importCd },
            shape = SonvraShapes.Stadium,
        ) {
            Text(stringResource(R.string.library_ytmusic_import))
        }
    }
}

@Composable
private fun YouTubeMusicStatusCard(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SonvraShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = SonvraSpacing.Hairline),
            )
        }
        TextButton(
            onClick = onAction,
            modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
        ) {
            Text(actionLabel)
        }
    }
}

private val skeletonRemotePlaylists = List(3) { index ->
    RemotePlaylistSummary(
        id = "skeleton-$index",
        title = "YouTube Music playlist",
        trackCount = 12,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    state: PlaylistDetailUiState,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onRemoveEntry: (Long) -> Unit,
    onMoveEntry: (Int, Int) -> Unit,
    onAddEntryToQueue: (Track) -> Unit,
    onResync: (ResyncMode) -> Unit = {},
    onDismissResync: () -> Unit = {},
    downloads: DownloadActions = DownloadActions(),
) {
    var renameDialog by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var resyncDialog by remember { mutableStateOf(false) }
    val playlist = state.playlist
    val available = state.tracks.filter { it.isAvailable }.map { it.track }
    val rowHeight = 68.dp
    val rowPitchPx = with(LocalDensity.current) { (rowHeight + SonvraSpacing.Hairline).toPx() }
    val haptic = LocalHapticFeedback.current
    val moveUpLabel = stringResource(R.string.playlist_move_up)
    val moveDownLabel = stringResource(R.string.playlist_move_down)
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    val hoverIndex = draggingIndex?.let { from ->
        QueueDrag.targetIndex(
            from = from,
            dragDyPx = dragOffset,
            rowHeightPx = rowPitchPx.toInt().coerceAtLeast(1),
            size = state.tracks.size,
        )
    }

    LaunchedEffect(hoverIndex) {
        if (draggingIndex != null && hoverIndex != null && hoverIndex != draggingIndex) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    if (resyncDialog) {
        AlertDialog(
            onDismissRequest = { resyncDialog = false },
            title = { Text(stringResource(R.string.playlist_update_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small)) {
                    Text(stringResource(R.string.playlist_update_body))
                    ResyncChoice(
                        label = stringResource(R.string.playlist_update_keep),
                        description = stringResource(R.string.playlist_update_keep_desc),
                        onClick = {
                            resyncDialog = false
                            onResync(ResyncMode.KEEP_MINE)
                        },
                    )
                    ResyncChoice(
                        label = stringResource(R.string.playlist_update_replace),
                        description = stringResource(R.string.playlist_update_replace_desc),
                        onClick = {
                            resyncDialog = false
                            onResync(ResyncMode.REPLACE_FROM_REMOTE)
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { resyncDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveTopBar(
            title = playlist?.name ?: stringResource(R.string.library_playlists),
            onBack = onBack,
            actions = {
                TonalCircleAction(
                    icon = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.track_more_actions),
                    onClick = { menuOpen = true },
                )
            },
        )
        if (menuOpen) {
            ExpressiveActionSheet(
                onDismiss = { menuOpen = false },
                title = playlist?.name ?: stringResource(R.string.library_playlists),
                subtitle = playlist?.let { playlistCountDuration(it) },
                actions = buildList {
                    if (available.any { downloads.stateOf(it).canDownload }) {
                        add(
                            ExpressiveMenuAction(
                                label = stringResource(R.string.download_all),
                                icon = Icons.Filled.Download,
                                onClick = { downloads.onDownloadAll(available) },
                            ),
                        )
                    }
                    if (playlist?.remote != null) {
                        add(
                            ExpressiveMenuAction(
                                label = stringResource(R.string.playlist_update_remote),
                                icon = Icons.Filled.Refresh,
                                onClick = { resyncDialog = true },
                            ),
                        )
                    }
                    add(
                        ExpressiveMenuAction(
                            label = stringResource(R.string.playlist_rename),
                            icon = Icons.Filled.Edit,
                            onClick = { renameDialog = true },
                        ),
                    )
                    add(
                        ExpressiveMenuAction(
                            label = stringResource(R.string.playlist_delete),
                            icon = Icons.Filled.Delete,
                            destructive = true,
                            onClick = onDelete,
                        ),
                    )
                },
            )
        }

        if (state.resync != ResyncState.Idle) {
            ResyncBanner(state = state.resync, onDismiss = onDismissResync)
        }

        if (state.tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LibraryMessage(
                    title = stringResource(R.string.playlist_empty_tracks_title),
                    body = stringResource(R.string.playlist_empty_tracks_body),
                )
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = SonvraSpacing.Medium,
                end = SonvraSpacing.Medium,
                bottom = SonvraSpacing.Large,
            ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        ) {
            item(key = "header", contentType = "header") {
                PlaylistHeader(
                    playlist = playlist,
                    available = available,
                    onPlayTracks = onPlayTracks,
                    onShuffle = onShuffle,
                    onAddToQueue = onAddToQueue,
                    onDownloadAll = if (available.any { downloads.stateOf(it).canDownload }) {
                        { downloads.onDownloadAll(available) }
                    } else {
                        null
                    },
                )
            }
            itemsIndexed(
                items = state.tracks,
                key = { _, entry -> entry.entryId },
                contentType = { _, _ -> "playlist_track" },
            ) { index, entry ->
                val isDragging = draggingIndex == index
                val itemShape = if (isDragging) {
                    SonvraShapes.Card
                } else {
                    groupedItemShape(index, state.tracks.size)
                }
                val containerColor by animateColorAsState(
                    targetValue = if (isDragging) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    animationSpec = effectsSpec(),
                    label = "playlistRowContainer",
                )
                val liftScale by animateFloatAsState(
                    targetValue = if (isDragging) 1.035f else 1f,
                    animationSpec = spatialSpec(),
                    label = "playlistRowScale",
                )
                val liftElevation by animateDpAsState(
                    targetValue = if (isDragging) 10.dp else 0.dp,
                    animationSpec = spatialSpec(),
                    label = "playlistRowElevation",
                )
                val neighborShift by animateFloatAsState(
                    targetValue = QueueDrag.neighborShiftSteps(index, draggingIndex, hoverIndex) * rowPitchPx,
                    animationSpec = spatialSpec(),
                    label = "playlistNeighborShift",
                )
                val titleColor = if (isDragging) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                val secondaryColor = if (isDragging) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                Row(
                    modifier = Modifier
                        .animateItem(placementSpec = spatialSpec())
                        .fillMaxWidth()
                        .heightIn(min = rowHeight)
                        .zIndex(if (isDragging) 2f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffset else neighborShift
                            scaleX = liftScale
                            scaleY = liftScale
                        }
                        .shadow(elevation = liftElevation, shape = itemShape)
                        .clip(itemShape)
                        .background(containerColor)
                        .pointerInput(index, state.tracks.size) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draggingIndex = index
                                    dragOffset = 0f
                                },
                                onDrag = { change, amount ->
                                    dragOffset += amount.y
                                    change.consume()
                                },
                                onDragEnd = {
                                    val from = draggingIndex
                                    if (from != null) {
                                        val to = QueueDrag.targetIndex(
                                            from = from,
                                            dragDyPx = dragOffset,
                                            rowHeightPx = rowPitchPx.toInt().coerceAtLeast(1),
                                            size = state.tracks.size,
                                        )
                                        if (to != from) onMoveEntry(from, to)
                                    }
                                    draggingIndex = null
                                    dragOffset = 0f
                                },
                                onDragCancel = {
                                    draggingIndex = null
                                    dragOffset = 0f
                                },
                            )
                        }
                        .clickable(enabled = entry.isAvailable) {
                            val start = available.indexOf(entry.track)
                            if (start >= 0) onPlayTracks(available, start)
                        }
                        .semantics {
                            customActions = buildList {
                                if (index > 0) {
                                    add(
                                        CustomAccessibilityAction(moveUpLabel) {
                                            onMoveEntry(index, index - 1)
                                            true
                                        },
                                    )
                                }
                                if (index < state.tracks.lastIndex) {
                                    add(
                                        CustomAccessibilityAction(moveDownLabel) {
                                            onMoveEntry(index, index + 1)
                                            true
                                        },
                                    )
                                }
                            }
                        }
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.DragHandle,
                        contentDescription = stringResource(R.string.playlist_reorder),
                        tint = secondaryColor,
                        modifier = Modifier.size(SonvraSizes.Glyph),
                    )
                    Spacer(Modifier.width(12.dp))
                    TrackArtwork(
                        artworkUri = entry.track.artworkUri,
                        modifier = Modifier
                            .size(44.dp)
                            .alpha(if (entry.isAvailable) 1f else 0.45f),
                        shape = SonvraShapes.Small,
                        contentDescription = "${entry.track.title} by ${entry.track.artist}",
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .alpha(if (entry.isAvailable) 1f else 0.45f),
                    ) {
                        Text(
                            text = entry.track.title,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (entry.isAvailable) {
                                trackSubtitle(entry.track)
                            } else {
                                stringResource(
                                    R.string.playlist_unavailable_label,
                                    trackSubtitle(entry.track),
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val download = downloads.stateOf(entry.track)
                    if (showsDownloadIndicator(download.status)) {
                        downloadStatusIcon(download.status)?.let { icon ->
                            Icon(
                                imageVector = icon,
                                contentDescription = downloadStatusLabel(download.status),
                                tint = if (isDragging) titleColor else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(SonvraSizes.Glyph),
                            )
                        }
                    }
                    PlaylistEntryMenu(
                        entry = entry,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.tracks.lastIndex,
                        iconTint = secondaryColor,
                        onAddToQueue = { onAddEntryToQueue(entry.track) },
                        onMoveUp = { onMoveEntry(index, index - 1) },
                        onMoveDown = { onMoveEntry(index, index + 1) },
                        onRemove = { onRemoveEntry(entry.entryId) },
                        downloadAction = download.menuAction,
                        onDownloadAction = { action ->
                            downloads.onAction(entry.track, action)
                        },
                    )
                }
            }
        }
    }

    if (renameDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.playlist_rename_title),
            confirmLabel = stringResource(R.string.playlist_save_action),
            initial = playlist?.name.orEmpty(),
            onDismiss = { renameDialog = false },
            onConfirm = {
                renameDialog = false
                onRename(it)
            },
        )
    }
}

@Composable
private fun PlaylistHeader(
    playlist: Playlist?,
    available: List<Track>,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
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
        PlaylistCover(
            artworkUris = playlist?.coverArtworkUris.orEmpty(),
            modifier = Modifier.size(SonvraSizes.DetailArtwork),
            cornerRadius = SonvraSizes.Small,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall)) {
            Text(
                text = playlist?.name.orEmpty(),
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist != null) {
                Text(
                    text = playlistCountDuration(playlist),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
            ) {
                Button(
                    onClick = { onPlayTracks(available, 0) },
                    enabled = available.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(SonvraSpacing.Small))
                    Text(
                        text = stringResource(R.string.playlist_play_all),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )
                }
                TonalCircleAction(
                    icon = Icons.Filled.Shuffle,
                    contentDescription = stringResource(R.string.playlist_shuffle),
                    onClick = { onShuffle(available.shuffled()) },
                    enabled = available.isNotEmpty(),
                )
                TonalCircleAction(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = stringResource(R.string.playlist_add_to_queue),
                    onClick = { onAddToQueue(available) },
                    enabled = available.isNotEmpty(),
                )
                if (onDownloadAll != null) {
                    TonalCircleAction(
                        icon = Icons.Filled.Download,
                        contentDescription = stringResource(R.string.download_all),
                        onClick = onDownloadAll,
                        enabled = available.isNotEmpty(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistEntryMenu(
    entry: PlaylistTrack,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onAddToQueue: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    iconTint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    downloadAction: DownloadAction? = null,
    onDownloadAction: ((DownloadAction) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(
            imageVector = Icons.Filled.MoreVert,
            contentDescription = stringResource(R.string.track_more_actions),
            tint = iconTint,
        )
    }
    if (open) {
        ExpressiveActionSheet(
            onDismiss = { open = false },
            title = entry.track.title,
            subtitle = trackSubtitle(entry.track),
            actions = buildList {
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
                add(
                    ExpressiveMenuAction(
                        label = stringResource(R.string.playlist_add_to_queue),
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        onClick = onAddToQueue,
                    ),
                )
                add(
                    ExpressiveMenuAction(
                        label = stringResource(R.string.playlist_move_up),
                        icon = Icons.Filled.ArrowUpward,
                        enabled = canMoveUp,
                        onClick = onMoveUp,
                    ),
                )
                add(
                    ExpressiveMenuAction(
                        label = stringResource(R.string.playlist_move_down),
                        icon = Icons.Filled.ArrowDownward,
                        enabled = canMoveDown,
                        onClick = onMoveDown,
                    ),
                )
                add(
                    ExpressiveMenuAction(
                        label = stringResource(R.string.playlist_remove_track),
                        icon = Icons.Filled.Delete,
                        destructive = true,
                        onClick = onRemove,
                    ),
                )
            },
        )
    }
}

@Composable
internal fun PlaylistNameDialog(
    title: String,
    confirmLabel: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.playlist_name_label)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlist_cancel_action))
            }
        },
    )
}

@Composable
private fun ResyncChoice(label: String, description: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SonvraSizes.TouchTarget)
            .background(MaterialTheme.colorScheme.surfaceContainer, SonvraShapes.Card)
            .clickable(onClick = onClick)
            .padding(SonvraSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(text = label, style = MaterialTheme.typography.titleSmallEmphasized)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ResyncBanner(state: ResyncState, onDismiss: () -> Unit) {
    val message = when (state) {
        ResyncState.Running -> stringResource(R.string.playlist_update_running)
        is ResyncState.Done -> stringResource(
            R.string.playlist_update_done,
            state.added,
            state.removed,
        )
        ResyncState.Failed -> stringResource(R.string.playlist_update_failed)
        ResyncState.Idle -> return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.Small)
            .background(
                color = if (state == ResyncState.Failed) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                shape = SonvraShapes.Card,
            )
            .padding(SonvraSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        if (state != ResyncState.Running) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Text(stringResource(R.string.youtube_import_done))
            }
        }
    }
}

@Composable
private fun playlistCountDuration(playlist: Playlist): String = stringResource(
    R.string.playlist_count_duration,
    pluralStringResource(
        R.plurals.library_song_count,
        playlist.trackCount,
        playlist.trackCount,
    ),
    playlistDuration(playlist.totalDurationMs),
)

@Composable
fun playlistDuration(totalMs: Long): String {
    val totalMinutes = ((totalMs + 59_999L) / 60_000L).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        stringResource(R.string.playlist_duration_hours, hours, minutes)
    } else {
        stringResource(R.string.playlist_duration_minutes, totalMinutes)
    }
}

private val previewPlaylists = listOf(
    Playlist(
        id = 1,
        name = "Late night drive",
        trackCount = 2,
        totalDurationMs = 48_000L,
    ),
    Playlist(
        id = 2,
        name = "Focus",
        trackCount = 1,
        totalDurationMs = 24_000L,
    ),
)

private val previewEntries = listOf(
    PlaylistTrack(
        entryId = 1,
        playlistId = 1,
        track = Track(
            id = "1",
            title = "Aurora Drift",
            artist = "Sonvra Test Tones",
            album = "Debug Sessions",
            durationMs = 24_000L,
        ),
        position = 0,
        isAvailable = true,
    ),
    PlaylistTrack(
        entryId = 2,
        playlistId = 1,
        track = Track(
            id = "2",
            title = "Night Bus",
            artist = "Sonvra Test Tones",
            album = "Debug Sessions",
            durationMs = 24_000L,
        ),
        position = 1,
        isAvailable = false,
    ),
)

@Preview(showBackground = true)
@Composable
private fun PlaylistsTabPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PlaylistsTabContent(
            playlists = previewPlaylists,
            recentlyDeleted = null,
            onOpenPlaylist = {},
            onCreate = {},
            onRename = { _, _ -> },
            onDelete = {},
            onUndoDelete = {},
            onDismissUndo = {},
            onImport = {},
        )
    }
}

private val previewRemotePlaylists = listOf(
    RemotePlaylistSummary(id = "LM", title = "Liked Music", trackCount = 42),
    RemotePlaylistSummary(id = "PL_synth_1", title = "Night Synth Mix", trackCount = 18),
)

@Preview(name = "YouTube Music playlists light", showBackground = true)
@Composable
private fun PlaylistsYouTubeMusicLightPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PlaylistsTabContent(
            playlists = previewPlaylists,
            recentlyDeleted = null,
            onOpenPlaylist = {},
            onCreate = {},
            onRename = { _, _ -> },
            onDelete = {},
            onUndoDelete = {},
            onDismissUndo = {},
            onImport = {},
            ytMusicState = YouTubeMusicPlaylistsUiState(
                sessionState = YouTubeWebSessionState.SignedIn("Synthetic Listener"),
                ytMusicEnabled = true,
                loaded = true,
                playlists = previewRemotePlaylists,
            ),
        )
    }
}

@Preview(name = "YouTube Music playlists dark", showBackground = true)
@Composable
private fun PlaylistsYouTubeMusicDarkPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PlaylistsTabContent(
            playlists = previewPlaylists,
            recentlyDeleted = null,
            onOpenPlaylist = {},
            onCreate = {},
            onRename = { _, _ -> },
            onDelete = {},
            onUndoDelete = {},
            onDismissUndo = {},
            onImport = {},
            ytMusicState = YouTubeMusicPlaylistsUiState(
                sessionState = YouTubeWebSessionState.SignedIn("Synthetic Listener"),
                ytMusicEnabled = true,
                loaded = true,
                playlists = previewRemotePlaylists,
            ),
        )
    }
}

@Preview(name = "YouTube Music playlists 200%", showBackground = true, fontScale = 2f)
@Composable
private fun PlaylistsYouTubeMusicLargeFontPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PlaylistsTabContent(
            playlists = previewPlaylists,
            recentlyDeleted = null,
            onOpenPlaylist = {},
            onCreate = {},
            onRename = { _, _ -> },
            onDelete = {},
            onUndoDelete = {},
            onDismissUndo = {},
            onImport = {},
            ytMusicState = YouTubeMusicPlaylistsUiState(
                sessionState = YouTubeWebSessionState.NeedsReauth,
                ytMusicEnabled = true,
            ),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistDetailPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PlaylistDetailScreen(
            state = PlaylistDetailUiState(
                playlist = previewPlaylists.first(),
                tracks = previewEntries,
            ),
            onBack = {},
            onRename = {},
            onDelete = {},
            onPlayTracks = { _, _ -> },
            onShuffle = {},
            onAddToQueue = {},
            onRemoveEntry = {},
            onMoveEntry = { _, _ -> },
            onAddEntryToQueue = {},
        )
    }
}
