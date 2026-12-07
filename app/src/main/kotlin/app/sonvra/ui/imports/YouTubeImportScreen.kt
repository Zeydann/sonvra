package app.sonvra.ui.imports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.ImportMatchStatus
import app.sonvra.core.domain.ImportReviewItem
import app.sonvra.core.domain.ImportSkipReason
import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.ImportedPlaylist
import app.sonvra.core.domain.PlaylistImportProgress
import app.sonvra.core.domain.PlaylistImportReview
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.YouTubeAccountState
import app.sonvra.core.domain.YouTubeChannel
import app.sonvra.ui.components.ExpressiveTopBar
import app.sonvra.ui.components.PillTabRow
import app.sonvra.ui.components.SegmentedCard
import app.sonvra.ui.components.SegmentedGroup
import app.sonvra.ui.components.TonalIconBadge
import app.sonvra.ui.player.TrackArtwork
import app.sonvra.ui.sources.sourceErrorText

/**
 * One screen for both import routes. The account tab is only a shortcut: the
 * link tab always works, even when sign-in is unconfigured or the grant died.
 */
@Composable
fun YouTubeImportScreen(
    state: YouTubeImportUiState,
    accountState: YouTubeAccountState,
    onBack: () -> Unit,
    onTabChange: (ImportTab) -> Unit,
    onLinkChange: (String) -> Unit,
    onSubmitLink: () -> Unit,
    onRefreshAccount: () -> Unit,
    onListPlaylists: () -> Unit,
    onPick: (RemotePlaylistSummary) -> Unit,
    onNameChange: (String) -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
    onReset: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onSignIn: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveTopBar(
            title = stringResource(R.string.youtube_import_title),
            onBack = onBack,
        )
        when (state.phase) {
            ImportPhase.DONE -> DonePanel(
                imported = state.imported,
                onOpenPlaylist = onOpenPlaylist,
                onDone = onReset,
            )
            ImportPhase.IMPORTING -> ProgressPanel(
                progress = state.progress,
                onCancel = onCancel,
            )
            ImportPhase.LISTING -> LoadingPanel(
                label = R.string.youtube_import_listing,
                onCancel = onCancel,
            )
            ImportPhase.REVIEWING -> LoadingPanel(
                label = R.string.youtube_import_reviewing,
                onCancel = onCancel,
            )
            ImportPhase.REVIEW -> ReviewPanel(
                state = state,
                onNameChange = onNameChange,
                onImport = onImport,
                onCancel = onCancel,
            )
            ImportPhase.PICKER -> PickerPanel(
                playlists = state.playlists,
                onPick = onPick,
                onBack = onCancel,
            )
            ImportPhase.IDLE -> IdlePanel(
                state = state,
                accountState = accountState,
                onTabChange = onTabChange,
                onLinkChange = onLinkChange,
                onSubmitLink = onSubmitLink,
                onRefreshAccount = onRefreshAccount,
                onListPlaylists = onListPlaylists,
                onSignIn = onSignIn,
            )
        }
    }
}

@Composable
private fun IdlePanel(
    state: YouTubeImportUiState,
    accountState: YouTubeAccountState,
    onTabChange: (ImportTab) -> Unit,
    onLinkChange: (String) -> Unit,
    onSubmitLink: () -> Unit,
    onRefreshAccount: () -> Unit,
    onListPlaylists: () -> Unit,
    onSignIn: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Column(modifier = Modifier.fillMaxSize()) {
        PillTabRow(
            labels = listOf(
                stringResource(R.string.youtube_import_tab_account),
                stringResource(R.string.youtube_import_tab_link),
            ),
            selectedIndex = if (state.tab == ImportTab.ACCOUNT) 0 else 1,
            onSelect = { index ->
                onTabChange(if (index == 0) ImportTab.ACCOUNT else ImportTab.LINK)
            },
        )
        Column(
            modifier = Modifier.padding(horizontal = SonvraSpacing.Medium),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            if (state.error != null) {
                ErrorCard(state.error)
            }
            if (state.tab == ImportTab.ACCOUNT) {
                AccountTab(
                    accountState = accountState,
                    onRefresh = onRefreshAccount,
                    onList = onListPlaylists,
                    onSignIn = onSignIn,
                )
            } else {
                OutlinedTextField(
                    value = state.link,
                    onValueChange = onLinkChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.youtube_import_link_label)) },
                    placeholder = { Text(stringResource(R.string.youtube_import_link_hint)) },
                    singleLine = true,
                    isError = state.linkError,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    shape = SonvraShapes.Card,
                    supportingText = if (state.linkError) {
                        { Text(stringResource(R.string.youtube_import_bad_link)) }
                    } else {
                        null
                    },
                )
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onSubmitLink()
                    },
                    enabled = state.link.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = SonvraSizes.TouchTarget),
                ) {
                    Text(stringResource(R.string.youtube_import_link_action))
                }
            }
        }
    }
}

@Composable
private fun AccountTab(
    accountState: YouTubeAccountState,
    onRefresh: () -> Unit,
    onList: () -> Unit,
    onSignIn: () -> Unit,
) {
    when (accountState) {
        YouTubeAccountState.NotConfigured -> InfoCard(
            title = stringResource(R.string.youtube_account_not_configured_title),
            body = stringResource(R.string.youtube_account_not_configured_body),
        )
        YouTubeAccountState.SignedOut, YouTubeAccountState.NeedsReauth -> {
            InfoCard(
                title = if (accountState == YouTubeAccountState.NeedsReauth) {
                    stringResource(R.string.youtube_account_needs_reauth_title)
                } else {
                    stringResource(R.string.youtube_account_signed_out_title)
                },
                body = stringResource(R.string.youtube_import_sign_in_required),
            )
            Button(
                onClick = onSignIn,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Text(stringResource(R.string.youtube_account_connect))
            }
        }
        YouTubeAccountState.Offline -> {
            InfoCard(
                title = stringResource(R.string.youtube_account_offline_title),
                body = stringResource(R.string.youtube_account_offline_body),
            )
            FilledTonalButton(
                onClick = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Icon(imageVector = Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.width(SonvraSpacing.Small))
                Text(stringResource(R.string.youtube_account_retry))
            }
        }
        YouTubeAccountState.QuotaExceeded -> InfoCard(
            title = stringResource(R.string.youtube_account_quota_title),
            body = stringResource(R.string.youtube_account_quota_body),
        )
        is YouTubeAccountState.SignedIn -> {
            InfoCard(
                title = accountState.channel.title.ifBlank {
                    stringResource(R.string.youtube_account_channel_fallback)
                },
                body = stringResource(R.string.youtube_account_signed_in_body),
            )
            Button(
                onClick = onList,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Text(stringResource(R.string.youtube_import_tab_account))
            }
        }
    }
}

@Composable
private fun PickerPanel(
    playlists: List<RemotePlaylistSummary>,
    onPick: (RemotePlaylistSummary) -> Unit,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (playlists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.youtube_import_picker_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(SonvraSpacing.Large),
                )
            }
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(
                start = SonvraSpacing.Medium,
                end = SonvraSpacing.Medium,
                bottom = SonvraSpacing.ExtraLarge,
            ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        ) {
            items(playlists, key = { it.id }) { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = SonvraSizes.Large)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = SonvraShapes.Card,
                        )
                        .clickable { onPick(playlist) }
                        .padding(SonvraSpacing.Small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TrackArtwork(
                        artworkUri = playlist.artworkUri,
                        modifier = Modifier.size(SonvraSizes.Large),
                        cornerRadius = SonvraSizes.Small,
                    )
                    Spacer(Modifier.width(SonvraSpacing.Medium))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.youtube_import_playlist_tracks,
                                playlist.trackCount,
                                playlist.trackCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewPanel(
    state: YouTubeImportUiState,
    onNameChange: (String) -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
) {
    val review = state.review ?: return
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(horizontal = SonvraSpacing.Medium),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            OutlinedTextField(
                value = state.name,
                onValueChange = onNameChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.youtube_import_name_label)) },
                singleLine = true,
                shape = SonvraShapes.Card,
            )
            Text(
                text = stringResource(
                    R.string.youtube_import_review_summary,
                    review.matchedCount,
                    review.uncertainCount,
                    review.notFoundCount,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.error != null) {
                ErrorCard(state.error)
            }
            if (review.items.isEmpty() || review.importableTracks.isEmpty()) {
                InfoCard(
                    title = stringResource(R.string.youtube_import_review_title),
                    body = stringResource(R.string.youtube_import_nothing),
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = SonvraSpacing.Medium,
                end = SonvraSpacing.Medium,
                top = SonvraSpacing.Small,
                bottom = SonvraSpacing.Small,
            ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        ) {
            items(review.items, key = { "${it.position}-${it.videoId}" }) { item ->
                ReviewRow(item)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SonvraSpacing.Medium),
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Text(stringResource(R.string.youtube_import_cancel))
            }
            Button(
                onClick = onImport,
                enabled = review.importableTracks.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Text(
                    pluralStringResource(
                        R.plurals.youtube_import_action,
                        review.importableTracks.size,
                        review.importableTracks.size,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ReviewRow(item: ImportReviewItem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SonvraSizes.Large)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = SonvraShapes.Card,
            )
            .padding(SonvraSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = when (item.status) {
                ImportMatchStatus.MATCHED -> Icons.Filled.CheckCircle
                ImportMatchStatus.UNCERTAIN -> Icons.Filled.Warning
                ImportMatchStatus.NOT_FOUND -> Icons.Filled.Block
            },
            contentDescription = when (item.status) {
                ImportMatchStatus.MATCHED -> null
                ImportMatchStatus.UNCERTAIN -> stringResource(R.string.youtube_import_item_unsure)
                ImportMatchStatus.NOT_FOUND -> stringResource(R.string.youtube_import_item_not_found)
            },
            tint = when (item.status) {
                ImportMatchStatus.MATCHED -> MaterialTheme.colorScheme.primary
                ImportMatchStatus.UNCERTAIN -> MaterialTheme.colorScheme.tertiary
                ImportMatchStatus.NOT_FOUND -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(SonvraSizes.Small),
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = if (item.status == ImportMatchStatus.NOT_FOUND) {
                reasonText(item.reason)
            } else {
                item.artist
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun reasonText(reason: ImportSkipReason?): String? = when (reason) {
    ImportSkipReason.UNAVAILABLE -> stringResource(R.string.youtube_import_reason_unavailable)
    ImportSkipReason.NOT_MUSIC -> stringResource(R.string.youtube_import_reason_not_music)
    ImportSkipReason.PRIVATE -> stringResource(R.string.youtube_import_reason_private)
    ImportSkipReason.DELETED -> stringResource(R.string.youtube_import_reason_deleted)
    ImportSkipReason.MALFORMED -> stringResource(R.string.youtube_import_reason_malformed)
    null -> null
}

@Composable
private fun LoadingPanel(label: Int, onCancel: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(SonvraSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = SonvraSpacing.Medium),
        )
        TextButton(
            onClick = onCancel,
            modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
        ) {
            Text(stringResource(R.string.youtube_import_cancel))
        }
    }
}

@Composable
private fun ProgressPanel(
    progress: PlaylistImportProgress?,
    onCancel: () -> Unit,
) {
    val (label, fraction) = when (progress) {
        is PlaylistImportProgress.Fetching -> stringResource(
            R.string.youtube_import_progress_fetching,
            progress.page,
        ) to null
        is PlaylistImportProgress.Matching -> stringResource(
            R.string.youtube_import_progress_matching,
            progress.done,
            progress.total,
        ) to (progress.done.toFloat() / progress.total.coerceAtLeast(1))
        is PlaylistImportProgress.Writing -> stringResource(
            R.string.youtube_import_progress_writing,
            progress.done,
            progress.total,
        ) to (progress.done.toFloat() / progress.total.coerceAtLeast(1))
        null -> stringResource(R.string.youtube_import_reviewing) to null
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(SonvraSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (fraction == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = SonvraSpacing.Medium),
        )
        TextButton(
            onClick = onCancel,
            modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
        ) {
            Text(stringResource(R.string.youtube_import_cancel))
        }
    }
}

@Composable
private fun DonePanel(
    imported: ImportedPlaylist?,
    onOpenPlaylist: (Long) -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(SonvraSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(SonvraSizes.ExtraLarge),
        )
        Text(
            text = stringResource(R.string.youtube_import_done_title),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            modifier = Modifier.padding(top = SonvraSpacing.Medium),
        )
        if (imported != null) {
            Text(
                text = stringResource(
                    R.string.youtube_import_done_body,
                    imported.added,
                    imported.skipped,
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = SonvraSpacing.Small),
            )
            if (imported.uncertain > 0) {
                Text(
                    pluralStringResource(
                        R.plurals.youtube_import_done_unsure,
                        imported.uncertain,
                        imported.uncertain,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = SonvraSpacing.Hairline),
                )
            }
        }
        Button(
            onClick = { imported?.let { onOpenPlaylist(it.localPlaylistId) } },
            enabled = imported != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = SonvraSpacing.Large)
                .heightIn(min = SonvraSizes.TouchTarget),
        ) {
            Text(stringResource(R.string.youtube_import_open))
        }
        TextButton(
            onClick = onDone,
            modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
        ) {
            Text(stringResource(R.string.youtube_import_done))
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    SegmentedCard {
        Row(
            modifier = Modifier.padding(SonvraSpacing.Medium),
            verticalAlignment = Alignment.Top,
        ) {
            TonalIconBadge(
                icon = Icons.Filled.Cloud,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(SonvraSpacing.Medium))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = SonvraSpacing.Hairline),
                )
            }
        }
    }
}

@Composable
private fun ErrorCard(error: SourceError) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = SonvraShapes.Card,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(SonvraSpacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                modifier = Modifier.size(SonvraSizes.Small),
            )
            Spacer(Modifier.width(SonvraSpacing.Small))
            Text(
                text = sourceErrorText(error),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

// region previews

private fun sampleReview(): PlaylistImportReview = PlaylistImportReview(
    source = ImportSource.YOUTUBE_ACCOUNT,
    remotePlaylistId = "PLexample",
    title = "Late night",
    items = listOf(
        ImportReviewItem(
            position = 0,
            videoId = "a",
            title = "Nightcall",
            artist = "Kavinsky",
            durationMs = 258_000,
            status = ImportMatchStatus.MATCHED,
        ),
        ImportReviewItem(
            position = 1,
            videoId = "b",
            title = "Midnight City",
            artist = "M83",
            durationMs = 244_000,
            status = ImportMatchStatus.UNCERTAIN,
        ),
        ImportReviewItem(
            position = 2,
            videoId = "c",
            title = "Gone video",
            artist = "",
            status = ImportMatchStatus.NOT_FOUND,
            reason = ImportSkipReason.PRIVATE,
        ),
    ),
)

@Composable
private fun PreviewScreen(
    state: YouTubeImportUiState,
    accountState: YouTubeAccountState = YouTubeAccountState.SignedOut,
) {
    YouTubeImportScreen(
        state = state,
        accountState = accountState,
        onBack = {},
        onTabChange = {},
        onLinkChange = {},
        onSubmitLink = {},
        onRefreshAccount = {},
        onListPlaylists = {},
        onPick = {},
        onNameChange = {},
        onImport = {},
        onCancel = {},
        onReset = {},
        onOpenPlaylist = {},
        onSignIn = {},
    )
}

@Preview(name = "Idle signed out", showBackground = true)
@Composable
private fun IdleSignedOutPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(YouTubeImportUiState())
    }
}

@Preview(name = "Idle signed in dark", showBackground = true)
@Composable
private fun IdleSignedInDarkPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Idle not configured", showBackground = true)
@Composable
private fun IdleNotConfiguredPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(),
            accountState = YouTubeAccountState.NotConfigured,
        )
    }
}

@Preview(name = "Idle needs reauth dark 200%", showBackground = true, fontScale = 2f)
@Composable
private fun IdleNeedsReauthDarkLargeText() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(),
            accountState = YouTubeAccountState.NeedsReauth,
        )
    }
}

@Preview(name = "Idle offline", showBackground = true)
@Composable
private fun IdleOfflinePreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(),
            accountState = YouTubeAccountState.Offline,
        )
    }
}

@Preview(name = "Idle quota dark", showBackground = true)
@Composable
private fun IdleQuotaDarkPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(),
            accountState = YouTubeAccountState.QuotaExceeded,
        )
    }
}

@Preview(name = "Import link", showBackground = true)
@Composable
private fun LinkPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                tab = ImportTab.LINK,
                link = "not a link",
                linkError = true,
            ),
        )
    }
}

@Preview(name = "Listing dark", showBackground = true)
@Composable
private fun ListingDarkPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(phase = ImportPhase.LISTING),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Import picker", showBackground = true)
@Composable
private fun PickerPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                phase = ImportPhase.PICKER,
                playlists = listOf(
                    RemotePlaylistSummary("1", "Late night", 42),
                    RemotePlaylistSummary("2", "Workout", 18),
                ),
            ),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Import review", showBackground = true)
@Composable
private fun ReviewPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                phase = ImportPhase.REVIEW,
                review = sampleReview(),
                name = "Late night",
            ),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Import review dark 200%", showBackground = true, fontScale = 2f)
@Composable
private fun ReviewPreviewDarkLargeText() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                phase = ImportPhase.REVIEW,
                review = sampleReview(),
                name = "Late night",
            ),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Import progress", showBackground = true)
@Composable
private fun ImportingPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                phase = ImportPhase.IMPORTING,
                progress = PlaylistImportProgress.Matching(done = 12, total = 40),
            ),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Import progress dark 200%", showBackground = true, fontScale = 2f)
@Composable
private fun ImportingDarkLargeText() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                phase = ImportPhase.IMPORTING,
                progress = PlaylistImportProgress.Writing(done = 33, total = 40),
            ),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Import done", showBackground = true)
@Composable
private fun DonePreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                phase = ImportPhase.DONE,
                imported = ImportedPlaylist(
                    localPlaylistId = 1,
                    added = 40,
                    skipped = 2,
                    uncertain = 1,
                ),
            ),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

@Preview(name = "Import done dark", showBackground = true)
@Composable
private fun DoneDarkPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        PreviewScreen(
            state = YouTubeImportUiState(
                phase = ImportPhase.DONE,
                imported = ImportedPlaylist(localPlaylistId = 1, added = 1, skipped = 0),
            ),
            accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        )
    }
}

// endregion
