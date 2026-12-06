package app.sonvra.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.connectedShape
import app.sonvra.core.domain.LibraryFilter
import app.sonvra.core.domain.LibraryFilterKind
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibrarySurface
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.SortDirection

@Composable
fun LibraryViewBar(
    surface: LibrarySurface,
    view: LibraryView,
    filterArtists: List<String>,
    filterAlbums: List<String>,
    onSortFieldChange: (LibrarySortField) -> Unit,
    onToggleDirection: () -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
) {
    var sortOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }

    val hasClear = view.filter.kind != LibraryFilterKind.ALL
    val chipCount = if (hasClear) 3 else 2

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = SonvraSpacing.Small, vertical = SonvraSpacing.ExtraSmall),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistChip(
            onClick = { sortOpen = true },
            label = { Text(stringResource(sortLabel(view.sortField))) },
            shape = connectedShape(0, chipCount),
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = null,
                )
            },
            trailingIcon = {
                Icon(
                    imageVector = if (view.direction == SortDirection.ASCENDING) {
                        Icons.Filled.ArrowUpward
                    } else {
                        Icons.Filled.ArrowDownward
                    },
                    contentDescription = stringResource(
                        if (view.direction == SortDirection.ASCENDING) {
                            R.string.sort_ascending
                        } else {
                            R.string.sort_descending
                        },
                    ),
                )
            },
        )
        AssistChip(
            onClick = { filterOpen = true },
            label = { Text(filterLabel(view.filter)) },
            shape = connectedShape(1, chipCount),
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.FilterList,
                    contentDescription = null,
                )
            },
        )
        if (hasClear) {
            AssistChip(
                onClick = { onFilterChange(LibraryFilter()) },
                label = { Text(stringResource(R.string.filter_clear)) },
                shape = connectedShape(2, chipCount),
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            )
        }
    }

    if (sortOpen) {
        SortSheet(
            surface = surface,
            current = view,
            onDismiss = { sortOpen = false },
            onSelectField = {
                onSortFieldChange(it)
                sortOpen = false
            },
            onDirection = onToggleDirection,
        )
    }

    if (filterOpen) {
        FilterSheet(
            current = view.filter,
            artists = filterArtists,
            albums = filterAlbums,
            onDismiss = { filterOpen = false },
            onSelect = {
                onFilterChange(it)
                filterOpen = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(
    surface: LibrarySurface,
    current: LibraryView,
    onDismiss: () -> Unit,
    onSelectField: (LibrarySortField) -> Unit,
    onDirection: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.Small,
            ),
        ) {
            Text(
                text = stringResource(R.string.sort_title_sheet),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(
                    horizontal = SonvraSpacing.Small,
                    vertical = SonvraSpacing.Small,
                ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small)) {
                FilterChip(
                    selected = current.direction == SortDirection.ASCENDING,
                    onClick = {
                        if (current.direction != SortDirection.ASCENDING) onDirection()
                    },
                    label = { Text(stringResource(R.string.sort_ascending)) },
                )
                FilterChip(
                    selected = current.direction == SortDirection.DESCENDING,
                    onClick = {
                        if (current.direction != SortDirection.DESCENDING) onDirection()
                    },
                    label = { Text(stringResource(R.string.sort_descending)) },
                )
            }
            fieldsFor(surface).forEach { field ->
                ChoiceRow(
                    label = stringResource(sortLabel(field)),
                    selected = current.sortField == field,
                    onClick = { onSelectField(field) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(
    current: LibraryFilter,
    artists: List<String>,
    albums: List<String>,
    onDismiss: () -> Unit,
    onSelect: (LibraryFilter) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            item {
                Text(
                    text = stringResource(R.string.filter_title_sheet),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(
                        horizontal = SonvraSpacing.Large,
                        vertical = SonvraSpacing.Small,
                    ),
                )
            }
            item {
                ChoiceRow(
                    label = stringResource(R.string.filter_all),
                    selected = current.kind == LibraryFilterKind.ALL,
                    onClick = { onSelect(LibraryFilter()) },
                )
            }
            item {
                ChoiceRow(
                    label = stringResource(R.string.filter_liked),
                    selected = current.kind == LibraryFilterKind.LIKED,
                    onClick = { onSelect(LibraryFilter(LibraryFilterKind.LIKED)) },
                )
            }
            item {
                ChoiceRow(
                    label = stringResource(R.string.filter_downloaded),
                    selected = current.kind == LibraryFilterKind.DOWNLOADED,
                    onClick = { onSelect(LibraryFilter(LibraryFilterKind.DOWNLOADED)) },
                )
            }
            if (artists.isNotEmpty()) {
                item {
                    SectionHeader(stringResource(R.string.filter_by_artist))
                }
                items(artists, key = { "artist:$it" }) { artist ->
                    ChoiceRow(
                        label = artist,
                        selected = current.kind == LibraryFilterKind.ARTIST &&
                            current.value.equals(artist, ignoreCase = true),
                        onClick = { onSelect(LibraryFilter(LibraryFilterKind.ARTIST, artist)) },
                    )
                }
            }
            if (albums.isNotEmpty()) {
                item {
                    SectionHeader(stringResource(R.string.filter_by_album))
                }
                items(albums, key = { "album:$it" }) { album ->
                    ChoiceRow(
                        label = album,
                        selected = current.kind == LibraryFilterKind.ALBUM &&
                            current.value.equals(album, ignoreCase = true),
                        onClick = { onSelect(LibraryFilter(LibraryFilterKind.ALBUM, album)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            horizontal = SonvraSpacing.Large,
            vertical = SonvraSpacing.Small,
        ),
    )
}

@Composable
private fun ChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SonvraSizes.TouchTarget)
            .clickable(onClick = onClick)
            .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.ExtraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = SonvraSpacing.Small),
        )
    }
}

@Composable
private fun filterLabel(filter: LibraryFilter): String = when (filter.kind) {
    LibraryFilterKind.ALL -> stringResource(R.string.filter_all)
    LibraryFilterKind.LIKED -> stringResource(R.string.filter_liked)
    LibraryFilterKind.DOWNLOADED -> stringResource(R.string.filter_downloaded)
    LibraryFilterKind.ARTIST -> stringResource(R.string.filter_artist_value, filter.value.orEmpty())
    LibraryFilterKind.ALBUM -> stringResource(R.string.filter_album_value, filter.value.orEmpty())
}

private fun fieldsFor(surface: LibrarySurface): List<LibrarySortField> =
    if (surface == LibrarySurface.ARTISTS) {
        listOf(
            LibrarySortField.TITLE,
            LibrarySortField.MOST_PLAYED,
            LibrarySortField.DURATION,
            LibrarySortField.DATE_ADDED,
        )
    } else {
        LibrarySortField.entries
    }

internal fun sortLabel(field: LibrarySortField): Int = when (field) {
    LibrarySortField.TITLE -> R.string.sort_title
    LibrarySortField.ARTIST -> R.string.sort_artist
    LibrarySortField.ALBUM -> R.string.sort_album
    LibrarySortField.DATE_ADDED -> R.string.sort_date_added
    LibrarySortField.MOST_PLAYED -> R.string.sort_most_played
    LibrarySortField.DURATION -> R.string.sort_duration
}
