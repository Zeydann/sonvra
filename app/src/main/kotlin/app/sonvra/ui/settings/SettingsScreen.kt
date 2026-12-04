package app.sonvra.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.BuildConfig
import app.sonvra.R
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.data.settings.ThemeMode
import app.sonvra.core.designsystem.theme.SonvraTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onFetchLyricsOnlineChange: (Boolean) -> Unit,
    onClearLyricsCache: () -> Unit,
) {
    val dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val cacheClearedMessage = stringResource(R.string.settings_lyrics_cache_cleared)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(title = { Text(stringResource(R.string.settings_title)) })
            LazyColumn {
                item { SectionHeader(stringResource(R.string.settings_appearance)) }
                ThemeMode.entries.forEach { mode ->
                    item {
                        ThemeModeRow(
                            label = stringResource(mode.labelRes()),
                            selected = settings.themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                        )
                    }
                }
                item {
                    SwitchSetting(
                        title = stringResource(R.string.settings_dynamic_color),
                        description = stringResource(
                            if (dynamicColorSupported) {
                                R.string.settings_dynamic_color_desc
                            } else {
                                R.string.settings_dynamic_color_unsupported
                            },
                        ),
                        checked = settings.dynamicColor,
                        enabled = dynamicColorSupported,
                        onCheckedChange = onDynamicColorChange,
                    )
                }
                item {
                    SwitchSetting(
                        title = stringResource(R.string.settings_amoled),
                        description = stringResource(R.string.settings_amoled_desc),
                        checked = settings.amoled,
                        enabled = true,
                        onCheckedChange = onAmoledChange,
                    )
                }

                item { SectionHeader(stringResource(R.string.settings_lyrics)) }
                item {
                    SwitchSetting(
                        title = stringResource(R.string.settings_lyrics_online),
                        description = stringResource(R.string.settings_lyrics_online_desc),
                        checked = settings.fetchLyricsOnline,
                        enabled = true,
                        onCheckedChange = onFetchLyricsOnlineChange,
                    )
                }
                item {
                    ListItem(
                        content = { Text(stringResource(R.string.settings_lyrics_clear)) },
                        supportingContent = {
                            Text(stringResource(R.string.settings_lyrics_clear_desc))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                onClearLyricsCache()
                                scope.launch { snackbarHostState.showSnackbar(cacheClearedMessage) }
                            },
                    )
                }

                item { SectionHeader(stringResource(R.string.settings_sources)) }
                item {
                    ListItem(
                        content = { Text(stringResource(R.string.settings_sources_none)) },
                        supportingContent = {
                            Text(stringResource(R.string.settings_sources_none_desc))
                        },
                    )
                }

                item { SectionHeader(stringResource(R.string.settings_about)) }
                item {
                    ListItem(
                        leadingContent = {
                            Icon(
                                painter = painterResource(R.drawable.ic_sonvra_mark),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        content = { Text(stringResource(R.string.settings_version)) },
                        trailingContent = { Text(BuildConfig.VERSION_NAME) },
                    )
                }
                item {
                    ListItem(
                        content = { Text(stringResource(R.string.settings_license)) },
                        trailingContent = { Text(stringResource(R.string.settings_license_value)) },
                    )
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun ThemeModeRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        content = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    )
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        SettingsScreen(
            settings = AppSettings(),
            onThemeModeChange = {},
            onDynamicColorChange = {},
            onAmoledChange = {},
            onFetchLyricsOnlineChange = {},
            onClearLyricsCache = {},
        )
    }
}
