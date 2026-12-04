package app.sonvra.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.component.EmptyState
import app.sonvra.core.designsystem.theme.SonvraTheme

private enum class LibraryFilter(@param:StringRes val labelRes: Int) {
    LIKED(R.string.library_liked),
    DOWNLOADS(R.string.library_downloads),
    ALBUMS(R.string.library_albums),
    ARTISTS(R.string.library_artists),
    PLAYLISTS(R.string.library_playlists),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen() {
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.LIKED) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.nav_library)) })
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            LibraryFilter.entries.forEach { entry ->
                FilterChip(
                    selected = filter == entry,
                    onClick = { filter = entry },
                    label = { Text(stringResource(entry.labelRes)) },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        EmptyState(
            title = stringResource(R.string.library_empty_title),
            body = stringResource(R.string.library_empty_body),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryScreenPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LibraryScreen()
    }
}
