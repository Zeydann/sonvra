package app.sonvra.ui

import app.sonvra.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data object LibraryRoute

@Serializable
data object SettingsRoute

@Serializable
data class AlbumDetailRoute(val albumId: String)

@Serializable
data class RemoteAlbumRoute(val sourceId: String, val albumId: String)

@Serializable
data class ArtistDetailRoute(val artistName: String)

@Serializable
data class PlaylistDetailRoute(val playlistId: Long)

@Serializable
data class YouTubeImportRoute(
    val playlistId: String? = null,
    val importSource: String? = null,
)

@Serializable
data object SourcesRoute

@Serializable
data object EqualizerRoute

@Serializable
data class SourceBrowseRoute(
    val sourceId: String,
    val kind: String,
    val id: String? = null,
    val title: String? = null,
)

internal enum class TopLevelDestination(
    val route: Any,
    val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(HomeRoute, R.string.nav_home, Icons.Filled.Home),
    SEARCH(SearchRoute, R.string.nav_search, Icons.Filled.Search),
    LIBRARY(LibraryRoute, R.string.nav_library, Icons.AutoMirrored.Filled.List),
    SETTINGS(SettingsRoute, R.string.nav_settings, Icons.Filled.Settings),
}
