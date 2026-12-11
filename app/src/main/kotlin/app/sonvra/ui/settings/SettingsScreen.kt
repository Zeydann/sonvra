@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.BuildConfig
import app.sonvra.R
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.data.settings.ThemeMode
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.domain.DownloadStorage
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.UpdateConfig
import app.sonvra.core.domain.UpdateErrorKind
import app.sonvra.core.domain.UpdateState
import app.sonvra.core.domain.YouTubeAccountState
import app.sonvra.core.domain.YouTubeChannel
import app.sonvra.core.domain.YouTubeWebSessionState
import app.sonvra.ui.components.ExpressiveHeader
import app.sonvra.ui.components.SegmentedCard
import app.sonvra.ui.components.SegmentedGroup
import app.sonvra.ui.components.TonalIconBadge
import app.sonvra.ui.downloads.downloadStorageLabel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onFetchLyricsOnlineChange: (Boolean) -> Unit,
    onKeepScreenOnInLyricsChange: (Boolean) -> Unit = {},
    onClearLyricsCache: () -> Unit,
    onOpenSources: () -> Unit,
    onYtMusicEnabledChange: (Boolean) -> Unit,
    onWifiQualityChange: (QualityLevel) -> Unit,
    onMobileQualityChange: (QualityLevel) -> Unit,
    onDownloadQualityChange: (QualityLevel) -> Unit,
    onDownloadWifiOnlyChange: (Boolean) -> Unit,
    onYoutubeDownloadsAllowedChange: (Boolean) -> Unit,
    onClearDownloads: () -> Unit,
    downloads: DownloadStorage,
    accountState: YouTubeAccountState,
    onConnectYouTube: () -> Unit,
    onDisconnectYouTube: () -> Unit,
    onRefreshYouTube: () -> Unit,
    onOpenYouTubeImport: () -> Unit,
    webSessionState: YouTubeWebSessionState,
    onConnectWebYouTube: () -> Unit,
    onDisconnectWebYouTube: () -> Unit,
    onRefreshWebYouTube: () -> Unit,
    updateState: UpdateState = UpdateState(),
    onCheckForUpdatesChange: (Boolean) -> Unit = {},
    onCheckForUpdatesNow: () -> Unit = {},
    onSkipUpdateVersion: (String) -> Unit = {},
    onSimulateUpdate: (() -> Unit)? = null,
    equalizerSupported: Boolean? = null,
    onEqualizerEnabledChange: (Boolean) -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
) {
    val dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val cacheClearedMessage = stringResource(R.string.settings_lyrics_cache_cleared)
    val downloadsClearedMessage = stringResource(R.string.settings_download_cleared)
    var qualityTarget by remember { mutableStateOf<QualityTarget?>(null) }
    var confirmClearDownloads by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var confirmWebDisconnect by remember { mutableStateOf(false) }

    if (confirmWebDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmWebDisconnect = false },
            title = { Text(stringResource(R.string.youtube_web_disconnect_title)) },
            text = { Text(stringResource(R.string.youtube_web_disconnect_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmWebDisconnect = false
                        onDisconnectWebYouTube()
                    },
                ) {
                    Text(stringResource(R.string.youtube_web_disconnect_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmWebDisconnect = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(R.string.youtube_account_disconnect_title)) },
            text = { Text(stringResource(R.string.youtube_account_disconnect_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDisconnect = false
                        onDisconnectYouTube()
                    },
                ) {
                    Text(stringResource(R.string.youtube_account_disconnect_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (confirmClearDownloads) {
        AlertDialog(
            onDismissRequest = { confirmClearDownloads = false },
            title = { Text(stringResource(R.string.settings_download_clear_title)) },
            text = { Text(stringResource(R.string.settings_download_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearDownloads = false
                        onClearDownloads()
                        scope.launch { snackbarHostState.showSnackbar(downloadsClearedMessage) }
                    },
                ) {
                    Text(stringResource(R.string.settings_download_clear_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDownloads = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    qualityTarget?.let { target ->
        QualityDialog(
            title = stringResource(
                when (target) {
                    QualityTarget.WIFI -> R.string.settings_quality_wifi
                    QualityTarget.MOBILE -> R.string.settings_quality_mobile
                    QualityTarget.DOWNLOAD -> R.string.settings_download_quality
                },
            ),
            selected = when (target) {
                QualityTarget.WIFI -> settings.wifiQuality
                QualityTarget.MOBILE -> settings.mobileQuality
                QualityTarget.DOWNLOAD -> settings.downloadQuality
            },
            onSelect = { level ->
                when (target) {
                    QualityTarget.WIFI -> onWifiQualityChange(level)
                    QualityTarget.MOBILE -> onMobileQualityChange(level)
                    QualityTarget.DOWNLOAD -> onDownloadQualityChange(level)
                }
                qualityTarget = null
            },
            onDismiss = { qualityTarget = null },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            ExpressiveHeader(title = stringResource(R.string.settings_title))
            LazyColumn(
                contentPadding = PaddingValues(
                    start = SonvraSpacing.Medium,
                    end = SonvraSpacing.Medium,
                    bottom = SonvraSpacing.ExtraLarge,
                ),
            ) {
                item {
                    SettingsSection(stringResource(R.string.settings_appearance)) {
                        ThemeModeButtonGroup(
                            selected = settings.themeMode,
                            onSelect = onThemeModeChange,
                            modifier = Modifier.padding(bottom = SonvraSpacing.Small),
                        )
                        SwitchSetting(
                            icon = Icons.Filled.Palette,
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
                            shape = groupedItemShape(0, 2),
                        )
                        SwitchSetting(
                            icon = Icons.Filled.Contrast,
                            title = stringResource(R.string.settings_amoled),
                            description = stringResource(R.string.settings_amoled_desc),
                            checked = settings.amoled,
                            enabled = true,
                            onCheckedChange = onAmoledChange,
                            shape = groupedItemShape(1, 2),
                        )
                    }
                }

                item {
                    SettingsSection(stringResource(R.string.settings_lyrics)) {
                        SwitchSetting(
                            icon = Icons.Filled.Lyrics,
                            title = stringResource(R.string.settings_lyrics_online),
                            description = stringResource(R.string.settings_lyrics_online_desc),
                            checked = settings.fetchLyricsOnline,
                            enabled = true,
                            onCheckedChange = onFetchLyricsOnlineChange,
                            shape = groupedItemShape(0, 3),
                        )
                        SwitchSetting(
                            icon = Icons.Filled.BrightnessHigh,
                            title = stringResource(R.string.settings_lyrics_keep_screen_on),
                            description = stringResource(R.string.settings_lyrics_keep_screen_on_desc),
                            checked = settings.keepScreenOnInLyrics,
                            enabled = true,
                            onCheckedChange = onKeepScreenOnInLyricsChange,
                            shape = groupedItemShape(1, 3),
                        )
                        ActionSetting(
                            icon = Icons.Filled.Delete,
                            title = stringResource(R.string.settings_lyrics_clear),
                            description = stringResource(R.string.settings_lyrics_clear_desc),
                            onClick = {
                                onClearLyricsCache()
                                scope.launch { snackbarHostState.showSnackbar(cacheClearedMessage) }
                            },
                            shape = groupedItemShape(2, 3),
                        )
                    }
                }

                item {
                    SettingsSection(stringResource(R.string.settings_quality)) {
                        ActionSetting(
                            icon = Icons.Filled.Wifi,
                            title = stringResource(R.string.settings_quality_wifi),
                            description = settings.wifiQuality.label(),
                            onClick = { qualityTarget = QualityTarget.WIFI },
                            shape = groupedItemShape(0, 2),
                        )
                        ActionSetting(
                            icon = Icons.Filled.Smartphone,
                            title = stringResource(R.string.settings_quality_mobile),
                            description = settings.mobileQuality.label(),
                            onClick = { qualityTarget = QualityTarget.MOBILE },
                            shape = groupedItemShape(1, 2),
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_quality_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = SonvraSpacing.Small,
                            end = SonvraSpacing.Small,
                            top = SonvraSpacing.Small,
                        ),
                    )
                }

                item {
                    SettingsSection(stringResource(R.string.settings_equalizer)) {
                        SwitchSetting(
                            icon = Icons.Filled.Equalizer,
                            title = stringResource(R.string.settings_equalizer_enabled),
                            description = stringResource(R.string.settings_equalizer_enabled_desc),
                            checked = settings.equalizerEnabled,
                            enabled = equalizerSupported != false,
                            onCheckedChange = onEqualizerEnabledChange,
                            shape = groupedItemShape(0, 2),
                        )
                        ActionSetting(
                            icon = Icons.Filled.Tune,
                            title = stringResource(R.string.settings_equalizer_preset),
                            description = settings.equalizerPreset.label(),
                            onClick = onOpenEqualizer,
                            shape = groupedItemShape(1, 2),
                        )
                    }
                }

                item {
                    val downloadRows = if (settings.ytMusicEnabled) 3 else 2
                    SettingsSection(stringResource(R.string.settings_downloads)) {
                        ActionSetting(
                            icon = Icons.Filled.Download,
                            title = stringResource(R.string.settings_download_quality),
                            description = settings.downloadQuality.label(),
                            onClick = { qualityTarget = QualityTarget.DOWNLOAD },
                            shape = groupedItemShape(0, downloadRows),
                        )
                        SwitchSetting(
                            icon = Icons.Filled.Wifi,
                            title = stringResource(R.string.settings_download_wifi_only),
                            description = stringResource(R.string.settings_download_wifi_only_desc),
                            checked = settings.downloadWifiOnly,
                            enabled = true,
                            onCheckedChange = onDownloadWifiOnlyChange,
                            shape = groupedItemShape(1, downloadRows),
                        )
                        if (settings.ytMusicEnabled) {
                            SwitchSetting(
                                icon = Icons.Filled.Cloud,
                                title = stringResource(R.string.settings_ytmusic_downloads),
                                description = stringResource(R.string.settings_ytmusic_downloads_desc),
                                checked = settings.youtubeDownloadsAllowed,
                                enabled = true,
                                onCheckedChange = onYoutubeDownloadsAllowedChange,
                                shape = groupedItemShape(2, downloadRows),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_download_quality_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = SonvraSpacing.Small,
                            end = SonvraSpacing.Small,
                            top = SonvraSpacing.Small,
                        ),
                    )
                }

                item {
                    val storageRows = if (downloads.count > 0) 2 else 1
                    SettingsSection(stringResource(R.string.settings_download_storage)) {
                        SegmentedCard(shape = groupedItemShape(0, storageRows)) {
                            SettingsRow(
                                title = if (downloads.count == 0) {
                                    stringResource(R.string.settings_download_empty)
                                } else {
                                    downloadStorageLabel(downloads)
                                },
                                subtitle = null,
                                badge = {
                                    TonalIconBadge(
                                        icon = Icons.Filled.Storage,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                },
                            )
                        }
                        if (downloads.count > 0) {
                            ActionSetting(
                                icon = Icons.Filled.Delete,
                                title = stringResource(R.string.settings_download_clear),
                                description = stringResource(R.string.settings_download_clear_desc),
                                onClick = { confirmClearDownloads = true },
                                shape = groupedItemShape(1, storageRows),
                            )
                        }
                    }
                }

                item {
                    SettingsSection(stringResource(R.string.settings_sources)) {
                        SwitchSetting(
                            icon = Icons.Filled.Cloud,
                            title = stringResource(R.string.settings_ytmusic),
                            description = stringResource(R.string.settings_ytmusic_desc),
                            checked = settings.ytMusicEnabled,
                            enabled = true,
                            onCheckedChange = onYtMusicEnabledChange,
                            shape = groupedItemShape(0, 2),
                        )
                        ActionSetting(
                            icon = Icons.Filled.Storage,
                            title = stringResource(R.string.settings_sources_manage),
                            description = stringResource(R.string.settings_sources_manage_desc),
                            onClick = onOpenSources,
                            shape = groupedItemShape(1, 2),
                        )
                    }
                }

                item {
                    SettingsSection(stringResource(R.string.youtube_account_section)) {
                        YouTubeAccountCard(
                            state = accountState,
                            onConnect = onConnectYouTube,
                            onDisconnect = { confirmDisconnect = true },
                            onRefresh = onRefreshYouTube,
                            shape = groupedItemShape(0, 3),
                        )
                        YouTubeWebAccountCard(
                            state = webSessionState,
                            onConnect = onConnectWebYouTube,
                            onDisconnect = { confirmWebDisconnect = true },
                            onRetry = onRefreshWebYouTube,
                            shape = groupedItemShape(1, 3),
                        )
                        ActionSetting(
                            icon = Icons.Filled.Download,
                            title = stringResource(R.string.youtube_import_title),
                            description = stringResource(R.string.youtube_account_read_only),
                            onClick = onOpenYouTubeImport,
                            shape = groupedItemShape(2, 3),
                        )
                    }
                }

                item {
                    val uriHandler = LocalUriHandler.current
                    val updateRows = if (onSimulateUpdate != null) 3 else 2
                    SettingsSection(stringResource(R.string.settings_updates_section)) {
                        SwitchSetting(
                            icon = Icons.Filled.SystemUpdate,
                            title = stringResource(R.string.settings_updates_toggle),
                            description = stringResource(R.string.settings_updates_privacy_note),
                            checked = settings.checkForUpdates,
                            enabled = true,
                            onCheckedChange = onCheckForUpdatesChange,
                            shape = groupedItemShape(0, updateRows),
                            subtitleMaxLines = 3,
                        )
                        UpdateStatusCard(
                            enabled = settings.checkForUpdates,
                            state = updateState,
                            onCheckNow = onCheckForUpdatesNow,
                            onDownload = { url ->
                                if (UpdateConfig.isAllowedReleaseUrl(url)) {
                                    uriHandler.openUri(url)
                                }
                            },
                            onSkipVersion = onSkipUpdateVersion,
                            shape = groupedItemShape(1, updateRows),
                        )
                        if (onSimulateUpdate != null) {
                            ActionSetting(
                                icon = Icons.Filled.Refresh,
                                title = stringResource(R.string.settings_updates_debug_simulate),
                                description = stringResource(R.string.settings_updates_debug_simulate_desc),
                                onClick = onSimulateUpdate,
                                shape = groupedItemShape(2, updateRows),
                            )
                        }
                    }
                }

                item {
                    SettingsSection(stringResource(R.string.settings_about)) {
                        SegmentedCard(shape = groupedItemShape(0, 2)) {
                            SettingsRow(
                                title = stringResource(R.string.settings_version),
                                subtitle = null,
                                badge = {
                                    TonalIconBadge(
                                        painter = painterResource(R.drawable.ic_sonvra_mark),
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                },
                                trailing = {
                                    Text(
                                        text = BuildConfig.VERSION_NAME,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                            )
                        }
                        SegmentedCard(shape = groupedItemShape(1, 2)) {
                            SettingsRow(
                                title = stringResource(R.string.settings_license),
                                subtitle = null,
                                badge = {
                                    TonalIconBadge(
                                        icon = Icons.Filled.Description,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                },
                                trailing = {
                                    Text(
                                        text = stringResource(R.string.settings_license_value),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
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
                .navigationBarsPadding(),
        )
    }
}

@Composable
private fun UpdateStatusCard(
    enabled: Boolean,
    state: UpdateState,
    onCheckNow: () -> Unit,
    onDownload: (String) -> Unit,
    onSkipVersion: (String) -> Unit,
    shape: Shape,
) {
    val available = state.available
    val showAvailable = enabled && available != null && !state.isSkipped
    val subtitle = when {
        !enabled -> stringResource(R.string.settings_updates_disabled_hint)
        state.checking -> stringResource(R.string.settings_updates_checking)
        showAvailable -> available.notes.ifBlank { null }
        state.isSkipped && available != null -> stringResource(
            R.string.settings_updates_skipped,
            available.version.versionName,
        )
        state.manualError == UpdateErrorKind.OFFLINE -> stringResource(
            R.string.settings_updates_error_offline,
        )
        state.manualError == UpdateErrorKind.RATE_LIMITED -> stringResource(
            R.string.settings_updates_error_rate_limited,
        )
        state.manualError == UpdateErrorKind.UNAVAILABLE -> stringResource(
            R.string.settings_updates_error_unavailable,
        )
        state.upToDateNotice -> stringResource(R.string.settings_updates_up_to_date)
        else -> null
    }
    val title = if (showAvailable && available != null) {
        stringResource(R.string.update_available_title, available.version.versionName)
    } else {
        stringResource(R.string.settings_updates_check_now)
    }

    SegmentedCard(shape = shape) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (enabled && !state.checking && !showAvailable) {
                        Modifier.clickable(role = Role.Button, onClick = onCheckNow)
                    } else {
                        Modifier
                    },
                ),
        ) {
            SettingsRow(
                title = title,
                subtitle = subtitle,
                subtitleMaxLines = if (showAvailable) 4 else 2,
                badge = {
                    TonalIconBadge(
                        icon = if (showAvailable) Icons.Filled.SystemUpdate else Icons.Filled.Refresh,
                        containerColor = if (showAvailable) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (showAvailable) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    )
                },
                trailing = {
                    if (!showAvailable && enabled && !state.checking) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
            if (showAvailable && available != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
                    modifier = Modifier.padding(
                        start = SonvraSpacing.Medium,
                        end = SonvraSpacing.Medium,
                        bottom = SonvraSpacing.Medium,
                    ),
                ) {
                    Button(
                        onClick = { onDownload(available.htmlUrl) },
                        enabled = UpdateConfig.isAllowedReleaseUrl(available.htmlUrl),
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
                    ) {
                        Text(stringResource(R.string.update_download))
                    }
                    TextButton(
                        onClick = { onSkipVersion(available.version.versionName) },
                        modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
                    ) {
                        Text(stringResource(R.string.update_skip_version))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(
                start = SonvraSpacing.Small,
                top = SonvraSpacing.Large,
                bottom = SonvraSpacing.Small,
            ),
        )
        SegmentedGroup(content = content)
    }
}

/**
 * Shared row skeleton: tonal icon badge, emphasized title, one-line subtitle
 * and an optional trailing control. Selection semantics live in [modifier] so
 * each row keeps the exact role it had before.
 */
@Composable
private fun SettingsRow(
    title: String,
    subtitle: String?,
    badge: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitleMaxLines: Int = 1,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SonvraSizes.Large)
            .padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        badge()
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

/**
 * Material 3 Expressive connected segmented toggle bar for System / Light / Dark.
 * Outer segments have pill ends; inner corners stay tight until selected, when
 * the active segment morphs into a full stadium pill.
 */
@Composable
private fun ThemeModeButtonGroup(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modes = ThemeMode.entries
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        modes.forEachIndexed { index, mode ->
            val checked = selected == mode
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val icon = when (mode) {
                ThemeMode.SYSTEM -> Icons.Filled.BrightnessAuto
                ThemeMode.LIGHT -> Icons.Filled.LightMode
                ThemeMode.DARK -> Icons.Filled.DarkMode
            }
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = { if (it) onSelect(mode) },
                shapes = shapes,
                colors = FilledTonalToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = SonvraSpacing.Small, vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(mode.labelRes()),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SwitchSetting(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shape: Shape = SonvraShapes.Card,
    subtitleMaxLines: Int = 1,
) {
    SegmentedCard(shape = shape) {
        SettingsRow(
            title = title,
            subtitle = description,
            badge = { tonalBadge(icon) },
            subtitleMaxLines = subtitleMaxLines,
            modifier = Modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
            trailing = {
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                )
            },
        )
    }
}

@Composable
private fun ActionSetting(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    shape: Shape = SonvraShapes.Card,
) {
    SegmentedCard(shape = shape) {
        SettingsRow(
            title = title,
            subtitle = description,
            badge = { tonalBadge(icon) },
            modifier = Modifier.clickable(onClick = onClick),
            trailing = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

/** Section accent: appearance primary, everything else cycles a tonal role. */
@Composable
private fun tonalBadge(icon: ImageVector) {
    TonalIconBadge(
        icon = icon,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
}

/**
 * Six distinct account states. Each one names what to do next instead of
 * collapsing into a generic error: an expired consent is not an outage, and a
 * quota wall is not something "retry" can fix.
 */
@Composable
private fun YouTubeAccountCard(
    state: YouTubeAccountState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    shape: Shape = SonvraShapes.Card,
) {
    val title: String
    val body: String
    var action: (@Composable () -> Unit)? = null
    when (state) {
        YouTubeAccountState.NotConfigured -> {
            title = stringResource(R.string.youtube_account_not_configured_title)
            body = stringResource(R.string.youtube_account_not_configured_body)
        }
        YouTubeAccountState.SignedOut -> {
            title = stringResource(R.string.youtube_account_signed_out_title)
            body = stringResource(R.string.youtube_account_signed_out_body)
            action = { AccountAction(stringResource(R.string.youtube_account_connect), onConnect) }
        }
        YouTubeAccountState.NeedsReauth -> {
            title = stringResource(R.string.youtube_account_needs_reauth_title)
            body = stringResource(R.string.youtube_account_needs_reauth_body)
            action = { AccountAction(stringResource(R.string.youtube_account_connect), onConnect) }
        }
        is YouTubeAccountState.SignedIn -> {
            title = state.channel.title.ifBlank {
                stringResource(R.string.youtube_account_channel_fallback)
            }
            body = stringResource(R.string.youtube_account_signed_in_body)
            action = {
                AccountAction(stringResource(R.string.youtube_account_disconnect), onDisconnect)
            }
        }
        YouTubeAccountState.Offline -> {
            title = stringResource(R.string.youtube_account_offline_title)
            body = stringResource(R.string.youtube_account_offline_body)
            action = { AccountAction(stringResource(R.string.youtube_account_retry), onRefresh) }
        }
        YouTubeAccountState.QuotaExceeded -> {
            title = stringResource(R.string.youtube_account_quota_title)
            body = stringResource(R.string.youtube_account_quota_body)
        }
    }
    SegmentedCard(shape = shape) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SonvraSizes.Large)
                .padding(
                    horizontal = SonvraSpacing.Medium,
                    vertical = SonvraSpacing.Small,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TonalIconBadge(
                icon = Icons.Filled.Cloud,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(SonvraSpacing.Medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = SonvraSpacing.Hairline),
                )
            }
            action?.invoke()
        }
    }
}

@Composable
private fun YouTubeWebAccountCard(
    state: YouTubeWebSessionState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRetry: () -> Unit,
    shape: Shape = SonvraShapes.Card,
) {
    val title: String
    val body: String
    val actionLabel: String
    val onAction: () -> Unit
    when (state) {
        YouTubeWebSessionState.SignedOut -> {
            title = stringResource(R.string.youtube_web_sign_in_title)
            body = stringResource(R.string.youtube_web_sign_in_desc)
            actionLabel = stringResource(R.string.youtube_web_sign_in_action)
            onAction = onConnect
        }
        is YouTubeWebSessionState.SignedIn -> {
            val name = state.accountName?.takeIf { it.isNotBlank() }
            title = name ?: stringResource(R.string.youtube_web_signed_in_title)
            body = if (name != null) {
                stringResource(R.string.youtube_web_signed_in_as, name)
            } else {
                stringResource(R.string.youtube_web_signed_in_desc)
            }
            actionLabel = stringResource(R.string.youtube_web_disconnect_action)
            onAction = onDisconnect
        }
        YouTubeWebSessionState.NeedsReauth -> {
            title = stringResource(R.string.youtube_account_needs_reauth_title)
            body = stringResource(R.string.youtube_web_needs_reauth_body)
            actionLabel = stringResource(R.string.youtube_web_sign_in_action)
            onAction = onConnect
        }
        YouTubeWebSessionState.Offline -> {
            title = stringResource(R.string.youtube_account_offline_title)
            body = stringResource(R.string.youtube_account_offline_body)
            actionLabel = stringResource(R.string.youtube_account_retry)
            onAction = onRetry
        }
    }
    SegmentedCard(shape = shape) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SonvraSizes.Large)
                .padding(
                    horizontal = SonvraSpacing.Medium,
                    vertical = SonvraSpacing.Small,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TonalIconBadge(
                icon = Icons.Filled.Cloud,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(SonvraSpacing.Medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = SonvraSpacing.Hairline),
                )
            }
            AccountAction(label = actionLabel, onClick = onAction)
        }
    }
}

@Composable
private fun AccountAction(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
    ) {
        Text(label)
    }
}

private enum class QualityTarget { WIFI, MOBILE, DOWNLOAD }

@Composable
private fun QualityLevel.label(): String = stringResource(
    when (this) {
        QualityLevel.LOSSLESS -> R.string.quality_lossless
        QualityLevel.HIGH -> R.string.quality_high
        QualityLevel.MEDIUM -> R.string.quality_medium
        QualityLevel.LOW -> R.string.quality_low
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualityDialog(
    title: String,
    selected: QualityLevel,
    onSelect: (QualityLevel) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val levels = QualityLevel.entries

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = SonvraSpacing.Large,
                    end = SonvraSpacing.Large,
                    bottom = SonvraSpacing.Large,
                ),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(bottom = SonvraSpacing.Medium),
            )
            Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline)) {
                levels.forEachIndexed { index, level ->
                    val isSelected = level == selected
                    val container = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = SonvraSizes.Large)
                            .clip(groupedItemShape(index, levels.size))
                            .background(container)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { onSelect(level) },
                            )
                            .padding(
                                horizontal = SonvraSpacing.Medium,
                                vertical = SonvraSpacing.Small,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = level.label(),
                            style = if (isSelected) {
                                MaterialTheme.typography.titleMediumEmphasized
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                            color = contentColor,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(SonvraShapes.Pill)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.quality_dialog_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    top = SonvraSpacing.Medium,
                    bottom = SonvraSpacing.Medium,
                ),
            )
            FilledTonalButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Text(
                    text = stringResource(R.string.action_close),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

@Composable
private fun SettingsScreenPreviewContent(
    accountState: YouTubeAccountState,
    dark: Boolean,
    webSessionState: YouTubeWebSessionState = YouTubeWebSessionState.SignedOut,
) {
    SonvraTheme(darkTheme = dark, dynamicColor = false, amoled = false) {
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
            onDownloadQualityChange = {},
            onDownloadWifiOnlyChange = {},
            onYoutubeDownloadsAllowedChange = {},
            onClearDownloads = {},
            downloads = DownloadStorage(),
            accountState = accountState,
            onConnectYouTube = {},
            onDisconnectYouTube = {},
            onRefreshYouTube = {},
            onOpenYouTubeImport = {},
            webSessionState = webSessionState,
            onConnectWebYouTube = {},
            onDisconnectWebYouTube = {},
            onRefreshWebYouTube = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    SettingsScreenPreviewContent(accountState = YouTubeAccountState.SignedOut, dark = false)
}

@Preview(name = "Connect not configured", showBackground = true)
@Composable
private fun SettingsAccountNotConfiguredPreview() {
    SettingsScreenPreviewContent(accountState = YouTubeAccountState.NotConfigured, dark = false)
}

@Preview(name = "Connect signed in dark", showBackground = true)
@Composable
private fun SettingsAccountSignedInDarkPreview() {
    SettingsScreenPreviewContent(
        accountState = YouTubeAccountState.SignedIn(YouTubeChannel(title = "Jack")),
        dark = true,
    )
}

@Preview(name = "Connect needs reauth", showBackground = true)
@Composable
private fun SettingsAccountNeedsReauthPreview() {
    SettingsScreenPreviewContent(accountState = YouTubeAccountState.NeedsReauth, dark = false)
}

@Preview(name = "Connect offline dark", showBackground = true)
@Composable
private fun SettingsAccountOfflineDarkPreview() {
    SettingsScreenPreviewContent(accountState = YouTubeAccountState.Offline, dark = true)
}

@Preview(name = "Connect quota 200%", showBackground = true, fontScale = 2f)
@Composable
private fun SettingsAccountQuotaLargeTextPreview() {
    SettingsScreenPreviewContent(accountState = YouTubeAccountState.QuotaExceeded, dark = false)
}

@Preview(name = "Web session signed in light", showBackground = true)
@Composable
private fun SettingsWebSignedInLightPreview() {
    SettingsScreenPreviewContent(
        accountState = YouTubeAccountState.NotConfigured,
        dark = false,
        webSessionState = YouTubeWebSessionState.SignedIn("Synthetic Listener"),
    )
}

@Preview(name = "Web session signed in dark", showBackground = true)
@Composable
private fun SettingsWebSignedInDarkPreview() {
    SettingsScreenPreviewContent(
        accountState = YouTubeAccountState.NotConfigured,
        dark = true,
        webSessionState = YouTubeWebSessionState.SignedIn("Synthetic Listener"),
    )
}

@Preview(name = "Web session needs reauth 200%", showBackground = true, fontScale = 2f)
@Composable
private fun SettingsWebNeedsReauthLargeTextPreview() {
    SettingsScreenPreviewContent(
        accountState = YouTubeAccountState.NotConfigured,
        dark = false,
        webSessionState = YouTubeWebSessionState.NeedsReauth,
    )
}
