package app.sonvra.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import app.sonvra.core.domain.QualityLevel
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
    onOpenSources: () -> Unit,
    onYtMusicEnabledChange: (Boolean) -> Unit,
    onWifiQualityChange: (QualityLevel) -> Unit,
    onMobileQualityChange: (QualityLevel) -> Unit,
) {
    val dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val cacheClearedMessage = stringResource(R.string.settings_lyrics_cache_cleared)
    var qualityTarget by remember { mutableStateOf<QualityTarget?>(null) }

    qualityTarget?.let { target ->
        QualityDialog(
            title = stringResource(
                if (target == QualityTarget.WIFI) {
                    R.string.settings_quality_wifi
                } else {
                    R.string.settings_quality_mobile
                },
            ),
            selected = if (target == QualityTarget.WIFI) {
                settings.wifiQuality
            } else {
                settings.mobileQuality
            },
            onSelect = { level ->
                when (target) {
                    QualityTarget.WIFI -> onWifiQualityChange(level)
                    QualityTarget.MOBILE -> onMobileQualityChange(level)
                }
                qualityTarget = null
            },
            onDismiss = { qualityTarget = null },
        )
    }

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

                item { SectionHeader(stringResource(R.string.settings_quality)) }
                item {
                    ListItem(
                        content = { Text(stringResource(R.string.settings_quality_wifi)) },
                        supportingContent = { Text(settings.wifiQuality.label()) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { qualityTarget = QualityTarget.WIFI },
                    )
                }
                item {
                    ListItem(
                        content = { Text(stringResource(R.string.settings_quality_mobile)) },
                        supportingContent = { Text(settings.mobileQuality.label()) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { qualityTarget = QualityTarget.MOBILE },
                    )
                }
                item {
                    Text(
                        text = stringResource(R.string.settings_quality_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                item { SectionHeader(stringResource(R.string.settings_sources)) }
                item {
                    SwitchSetting(
                        title = stringResource(R.string.settings_ytmusic),
                        description = stringResource(R.string.settings_ytmusic_desc),
                        checked = settings.ytMusicEnabled,
                        enabled = true,
                        onCheckedChange = onYtMusicEnabledChange,
                    )
                }
                item {
                    ListItem(
                        content = { Text(stringResource(R.string.settings_sources_manage)) },
                        supportingContent = {
                            Text(stringResource(R.string.settings_sources_manage_desc))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onOpenSources),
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

private enum class QualityTarget { WIFI, MOBILE }

@Composable
private fun QualityLevel.label(): String = stringResource(
    when (this) {
        QualityLevel.LOSSLESS -> R.string.quality_lossless
        QualityLevel.HIGH -> R.string.quality_high
        QualityLevel.MEDIUM -> R.string.quality_medium
        QualityLevel.LOW -> R.string.quality_low
    },
)

@Composable
private fun QualityDialog(
    title: String,
    selected: QualityLevel,
    onSelect: (QualityLevel) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                QualityLevel.entries.forEach { level ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = level == selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(level) },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = level == selected, onClick = null)
                        Text(
                            text = level.label(),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.quality_dialog_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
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
            onOpenSources = {},
            onYtMusicEnabledChange = {},
            onWifiQualityChange = {},
            onMobileQualityChange = {},
        )
    }
}
