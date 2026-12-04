package app.sonvra.ui.search

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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

private enum class SearchFilter(@param:StringRes val labelRes: Int) {
    SONGS(R.string.filter_songs),
    ALBUMS(R.string.filter_albums),
    ARTISTS(R.string.filter_artists),
    PLAYLISTS(R.string.filter_playlists),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onOpenSettings: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(SearchFilter.SONGS) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.nav_search)) })
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = { Text(stringResource(R.string.search_placeholder)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                )
            },
            singleLine = true,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SearchFilter.entries.forEach { entry ->
                FilterChip(
                    selected = filter == entry,
                    onClick = { filter = entry },
                    label = { Text(stringResource(entry.labelRes)) },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        EmptyState(
            title = stringResource(R.string.search_empty_title),
            body = stringResource(R.string.search_empty_body),
            actionLabel = stringResource(R.string.action_open_settings),
            onAction = onOpenSettings,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SearchScreenPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        SearchScreen(onOpenSettings = {})
    }
}
