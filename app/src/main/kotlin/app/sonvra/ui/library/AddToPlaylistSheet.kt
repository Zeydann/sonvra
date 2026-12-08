@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.sonvra.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.Track
import kotlinx.coroutines.launch

@Composable
fun AddToPlaylistSheet(
    tracks: List<Track>,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onAdd: suspend (Long, List<Track>) -> PlaylistAddResult,
    onCreate: suspend (String, List<Track>) -> PlaylistAddResult,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var newPlaylistDialog by remember { mutableStateOf(false) }
    var createdOutcome by remember { mutableStateOf<Pair<PlaylistAddResult, String>?>(null) }
    val createdMessage = createdOutcome?.let { (result, name) ->
        stringResource(
            if (result == PlaylistAddResult.ADDED) {
                R.string.playlist_added_to
            } else {
                R.string.playlist_already_in
            },
            name,
        )
    }

    LaunchedEffect(createdMessage) {
        if (createdMessage != null) {
            snackbarHostState.showSnackbar(createdMessage)
            createdOutcome = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Box(modifier = Modifier.fillMaxHeight(0.75f)) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.playlist_choose_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    modifier = Modifier.padding(
                        start = SonvraSpacing.Large,
                        end = SonvraSpacing.Large,
                        top = SonvraSpacing.ExtraSmall,
                        bottom = SonvraSpacing.Medium,
                    ),
                )
                FilledTonalButton(
                    onClick = { newPlaylistDialog = true },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SonvraSpacing.Medium)
                        .heightIn(min = 52.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(SonvraSpacing.Small))
                    Text(
                        text = stringResource(R.string.playlist_new_option),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )
                }
                Spacer(Modifier.height(SonvraSpacing.Medium))
                if (playlists.isEmpty()) {
                    Text(
                        text = stringResource(R.string.library_playlists_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = SonvraSpacing.Large,
                            vertical = SonvraSpacing.Medium,
                        ),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = SonvraSpacing.Medium,
                            end = SonvraSpacing.Medium,
                            bottom = SonvraSpacing.Large,
                        ),
                        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
                    ) {
                        itemsIndexed(
                            items = playlists,
                            key = { _, playlist -> playlist.id },
                            contentType = { _, _ -> "playlist" },
                        ) { index, playlist ->
                            val addedMessage = stringResource(
                                R.string.playlist_added_to,
                                playlist.name,
                            )
                            val alreadyMessage = stringResource(
                                R.string.playlist_already_in,
                                playlist.name,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = SonvraSizes.ExtraLarge)
                                    .clip(groupedItemShape(index, playlists.size))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable {
                                        scope.launch {
                                            val result = onAdd(playlist.id, tracks)
                                            snackbarHostState.showSnackbar(
                                                if (result == PlaylistAddResult.ADDED) {
                                                    addedMessage
                                                } else {
                                                    alreadyMessage
                                                },
                                            )
                                        }
                                    }
                                    .padding(
                                        horizontal = SonvraSpacing.Medium,
                                        vertical = SonvraSpacing.Small,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PlaylistCover(
                                    artworkUris = playlist.coverArtworkUris,
                                    modifier = Modifier.size(48.dp),
                                    cornerRadius = 12.dp,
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
                                        text = pluralStringResource(
                                            R.plurals.library_song_count,
                                            playlist.trackCount,
                                            playlist.trackCount,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
    }

    if (newPlaylistDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.playlist_create_title),
            confirmLabel = stringResource(R.string.playlist_create_action),
            initial = "",
            onDismiss = { newPlaylistDialog = false },
            onConfirm = { name ->
                newPlaylistDialog = false
                scope.launch {
                    val result = onCreate(name, tracks)
                    createdOutcome = result to name.trim()
                }
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AddToPlaylistSheetPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        AddToPlaylistSheet(
            tracks = listOf(
                Track(
                    id = "1",
                    title = "Aurora Drift",
                    artist = "Sonvra Test Tones",
                ),
            ),
            playlists = listOf(
                Playlist(id = 1, name = "Late night drive", trackCount = 2),
                Playlist(id = 2, name = "Focus", trackCount = 1),
            ),
            onDismiss = {},
            onAdd = { _, _ -> PlaylistAddResult.ADDED },
            onCreate = { _, _ -> PlaylistAddResult.ADDED },
        )
    }
}
