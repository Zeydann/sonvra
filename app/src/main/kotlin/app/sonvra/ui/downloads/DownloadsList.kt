package app.sonvra.ui.downloads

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.DownloadFailure
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.Track
import app.sonvra.ui.library.LibraryMessage
import app.sonvra.ui.library.LibraryTrackRow
import app.sonvra.ui.library.trackSubtitle
import app.sonvra.ui.player.TrackArtwork

/**
 * The Downloads tab: what is saved, what is in flight and what failed. Rows
 * keep the shared song-row shape so a downloaded track reads like any other,
 * with the download action in the overflow instead of the favorite heart.
 */
@Composable
fun DownloadsList(
    state: DownloadsUiState,
    currentTrack: Track?,
    onPlayTrack: (Track) -> Unit,
    onAction: (Track, DownloadAction) -> Unit,
) {
    if (state.records.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LibraryMessage(
                title = stringResource(R.string.library_downloads_empty_title),
                body = stringResource(R.string.library_downloads_empty_body),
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
        if (state.storage.count > 0) {
            item(key = "storage") {
                Text(
                    text = downloadStorageLabel(state.storage),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = SonvraSpacing.Small,
                        vertical = SonvraSpacing.Small,
                    ),
                )
            }
        }
        itemsIndexed(state.records, key = { _, record -> record.key }) { _, record ->
            val track = record.toTrack()
            if (record.isDownloaded) {
                LibraryTrackRow(
                    track = track,
                    onClick = { onPlayTrack(track) },
                    onToggleFavorite = {},
                    showFavorite = false,
                    downloadStatus = DownloadStatus.COMPLETED,
                    downloadAction = DownloadAction.DELETE,
                    onDownloadAction = { action -> onAction(track, action) },
                    current = currentTrack.matches(track),
                )
            } else {
                DownloadRow(
                    record = record,
                    canDownload = state.canDownload(track),
                    onAction = { action -> onAction(track, action) },
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    record: DownloadRecord,
    canDownload: Boolean,
    onAction: (DownloadAction) -> Unit,
) {
    val track = record.toTrack()
    var menuOpen by remember { mutableStateOf(false) }
    val primary = primaryDownloadAction(record.status, canDownload)
    val fraction = if (record.bytesTotal > 0L) {
        (record.bytesDone.toFloat() / record.bytesTotal.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SonvraSizes.Large)
            .clip(SonvraShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(
                horizontal = SonvraSpacing.Small,
                vertical = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkUri = track.artworkUri,
            modifier = Modifier.size(SonvraSizes.Medium),
            shape = SonvraShapes.Small,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = trackSubtitle(track),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            DownloadStateLine(record = record, fraction = fraction)
        }
        if (primary != null) {
            IconButton(onClick = { onAction(primary) }) {
                Icon(
                    imageVector = downloadActionIcon(primary),
                    contentDescription = downloadActionLabel(primary),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.track_more_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (!isTerminal(record.status)) {
                    DropdownMenuItem(
                        text = { Text(downloadActionLabel(DownloadAction.CANCEL)) },
                        leadingIcon = {
                            Icon(
                                imageVector = downloadActionIcon(DownloadAction.CANCEL),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onAction(DownloadAction.CANCEL)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(downloadActionLabel(DownloadAction.DELETE)) },
                    leadingIcon = {
                        Icon(
                            imageVector = downloadActionIcon(DownloadAction.DELETE),
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onAction(DownloadAction.DELETE)
                    },
                )
            }
        }
    }
}

@Composable
private fun DownloadStateLine(record: DownloadRecord, fraction: Float?) {
    val status = downloadStatusLabel(record.status) ?: return
    Text(
        text = if (record.status == DownloadStatus.FAILED) {
            stringResource(
                R.string.download_failed_because,
                status,
                downloadFailureLabel(record.failure ?: DownloadFailure.UNKNOWN),
            )
        } else {
            status
        },
        style = MaterialTheme.typography.labelSmall,
        color = if (record.status == DownloadStatus.FAILED) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (fraction != null && (record.status == DownloadStatus.RUNNING ||
            record.status == DownloadStatus.PAUSED)
    ) {
        Spacer(Modifier.height(SonvraSpacing.ExtraSmall))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun isTerminal(status: DownloadStatus): Boolean =
    status == DownloadStatus.COMPLETED || status == DownloadStatus.CANCELED

private fun Track?.matches(track: Track): Boolean =
    this != null && sourceId == track.sourceId && id == track.id

@Preview(showBackground = true)
@Composable
private fun DownloadsListPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        DownloadsList(
            state = DownloadsUiState(
                records = listOf(
                    DownloadRecord(
                        sourceId = "navidrome",
                        trackId = "1",
                        title = "Aurora Drift",
                        artist = "Sonvra Test Tones",
                        album = "Debug Sessions",
                        status = DownloadStatus.RUNNING,
                        bytesDone = 2_000_000,
                        bytesTotal = 8_000_000,
                    ),
                    DownloadRecord(
                        sourceId = "navidrome",
                        trackId = "2",
                        title = "Night Bus",
                        artist = "Sonvra Test Tones",
                        album = "Debug Sessions",
                        status = DownloadStatus.COMPLETED,
                        filePath = "/data/downloads/Night Bus.flac",
                        sizeBytes = 12_000_000,
                    ),
                ),
            ),
            currentTrack = null,
            onPlayTrack = {},
            onAction = { _, _ -> },
        )
    }
}
