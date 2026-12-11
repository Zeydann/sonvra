@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.sources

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sonvra.R
import app.sonvra.core.data.source.ConnectionTest
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceType
import app.sonvra.ui.components.ExpressiveActionSheet
import app.sonvra.ui.components.ExpressiveMenuAction
import app.sonvra.ui.components.ExpressiveTopBar
import app.sonvra.ui.components.TonalCircleAction
import app.sonvra.ui.components.TonalIconBadge

@Composable
fun SourcesScreen(
    viewModel: SourcesViewModel,
    onBack: () -> Unit,
    onBrowse: (SourceConfig) -> Unit,
) {
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    val ytMusicEnabled by viewModel.ytMusicEnabled.collectAsStateWithLifecycle()
    val busyId by viewModel.busyId.collectAsStateWithLifecycle()
    val tests by viewModel.testResults.collectAsStateWithLifecycle()
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    var choosingType by remember { mutableStateOf(false) }

    SourcesContent(
        sources = sources,
        busyId = busyId,
        tests = tests,
        onBack = onBack,
        onAdd = { choosingType = true },
        onAddAddon = { viewModel.openNew(SourceType.ADDON) },
        onEdit = viewModel::open,
        onTest = viewModel::test,
        onDismissTest = viewModel::dismissTest,
        onToggle = viewModel::setEnabled,
        onMove = viewModel::move,
        onDelete = viewModel::delete,
        onBrowse = onBrowse,
        onConfirmPin = viewModel::confirmPin,
    )

    if (choosingType) {
        AddSourceTypeDialog(
            ytMusicEnabled = ytMusicEnabled,
            onAddon = {
                choosingType = false
                viewModel.openNew(SourceType.ADDON)
            },
            onSubsonic = {
                choosingType = false
                viewModel.openNew(SourceType.SUBSONIC)
            },
            onYoutubeMusic = {
                choosingType = false
                viewModel.openNew(SourceType.YOUTUBE_MUSIC)
            },
            onDismiss = { choosingType = false },
        )
    }

    editor?.let { state ->
        SourceEditorDialog(
            state = state,
            onChange = viewModel::update,
            onSave = viewModel::save,
            onTest = viewModel::testEditor,
            onConfirmPin = viewModel::confirmEditorPin,
            onDismiss = viewModel::closeEditor,
        )
    }
}

@Composable
private fun SourcesContent(
    sources: List<SourceConfig>,
    busyId: String?,
    tests: Map<String, ConnectionTest>,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onAddAddon: () -> Unit,
    onEdit: (SourceConfig) -> Unit,
    onTest: (String) -> Unit,
    onDismissTest: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onMove: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onBrowse: (SourceConfig) -> Unit,
    onConfirmPin: (String, String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveTopBar(
            title = stringResource(R.string.sources_title),
            onBack = onBack,
            actions = {
                TonalCircleAction(
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.sources_add),
                    onClick = onAdd,
                )
            },
        )

        val totalRows = sources.size + 1
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = SonvraSpacing.Medium,
                end = SonvraSpacing.Medium,
                top = SonvraSpacing.Small,
                bottom = SonvraSpacing.Large,
            ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        ) {
            item(key = "order-heading") {
                Text(
                    text = stringResource(R.string.sources_order_heading),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        start = SonvraSpacing.Small,
                        bottom = SonvraSpacing.Small,
                    ),
                )
            }
            itemsIndexed(sources, key = { _, item -> item.id }) { index, source ->
                SourceRow(
                    rank = index + 1,
                    source = source,
                    shape = groupedItemShape(index, totalRows),
                    busy = busyId == source.id,
                    canMoveUp = index > 0,
                    canMoveDown = index < sources.lastIndex,
                    onEdit = { onEdit(source) },
                    onTest = { onTest(source.id) },
                    onToggle = { enabled -> onToggle(source.id, enabled) },
                    onMoveUp = { onMove(source.id, true) },
                    onMoveDown = { onMove(source.id, false) },
                    onDelete = { onDelete(source.id) },
                    onBrowse = { onBrowse(source) },
                )
            }
            item(key = "add-addon-row") {
                AddAddonRow(
                    shape = groupedItemShape(sources.size, totalRows),
                    onClick = onAddAddon,
                )
            }
            item(key = "order-footer") {
                Text(
                    text = stringResource(R.string.sources_order_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = SonvraSpacing.Small,
                        end = SonvraSpacing.Small,
                        top = SonvraSpacing.Medium,
                    ),
                )
            }
        }
    }

    tests.forEach { (id, result) ->
        val source = sources.firstOrNull { it.id == id }
        SourceTestDialog(
            sourceName = source?.displayName.orEmpty(),
            result = result,
            onConfirmPin = { fingerprint -> onConfirmPin(id, fingerprint) },
            onDismiss = { onDismissTest(id) },
        )
    }
}

@Composable
private fun AddAddonRow(
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .heightIn(min = SonvraSizes.TouchTarget)
            .padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.Medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(24.dp))
        TonalIconBadge(
            icon = Icons.Filled.Add,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.sources_add_addon_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Text(
                text = stringResource(R.string.sources_add_addon_row_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AddSourceTypeDialog(
    ytMusicEnabled: Boolean,
    onAddon: () -> Unit,
    onSubsonic: () -> Unit,
    onYoutubeMusic: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = SonvraShapes.Panel,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SonvraSpacing.Large),
            ) {
                Text(
                    text = stringResource(R.string.sources_add_choose),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
                Spacer(Modifier.height(SonvraSpacing.Medium))
                Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline)) {
                    SourceTypeOptionRow(
                        title = stringResource(R.string.sources_add_addon_title),
                        subtitle = stringResource(R.string.sources_add_addon_row_desc),
                        icon = Icons.Filled.Extension,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = groupedItemShape(0, 3),
                        enabled = true,
                        onClick = onAddon,
                    )
                    SourceTypeOptionRow(
                        title = stringResource(R.string.sources_type_subsonic),
                        subtitle = stringResource(R.string.sources_add_subsonic_desc),
                        icon = Icons.Filled.Storage,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = groupedItemShape(1, 3),
                        enabled = true,
                        onClick = onSubsonic,
                    )
                    SourceTypeOptionRow(
                        title = stringResource(R.string.sources_type_youtube_music),
                        subtitle = if (ytMusicEnabled) {
                            stringResource(R.string.sources_add_youtube_desc)
                        } else {
                            stringResource(R.string.sources_ytm_enable_first)
                        },
                        icon = Icons.Filled.PlayCircle,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = groupedItemShape(2, 3),
                        enabled = ytMusicEnabled,
                        onClick = onYoutubeMusic,
                    )
                }
                Spacer(Modifier.height(SonvraSpacing.Medium))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(
                        onClick = onDismiss,
                        shape = SonvraShapes.Pill,
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceTypeOptionRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    shape: androidx.compose.ui.graphics.Shape,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = SonvraSizes.TouchTarget)
            .padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.Medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TonalIconBadge(
            icon = icon,
            containerColor = if (enabled) {
                containerColor
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            contentColor = if (enabled) {
                contentColor
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SourceRow(
    rank: Int,
    source: SourceConfig,
    shape: androidx.compose.ui.graphics.Shape,
    busy: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onBrowse: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val badgeIcon = when (source.type) {
        SourceType.ADDON -> Icons.Filled.Extension
        SourceType.JIOSAAVN -> Icons.Filled.GraphicEq
        SourceType.YOUTUBE_MUSIC -> Icons.Filled.PlayCircle
        else -> Icons.Filled.Storage
    }
    val badgeBg = when (source.type) {
        SourceType.ADDON -> MaterialTheme.colorScheme.primaryContainer
        SourceType.JIOSAAVN -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeFg = when (source.type) {
        SourceType.ADDON -> MaterialTheme.colorScheme.onPrimaryContainer
        SourceType.JIOSAAVN -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val title = if (source.type == SourceType.ADDON &&
        source.displayName.startsWith("http", ignoreCase = true)
    ) {
        (source.health as? SourceHealth.Ok)?.detail
            ?.substringBefore(" · ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.sources_addon_cap)
    } else {
        source.displayName
    }
    val subtitle = when (source.type) {
        SourceType.ADDON -> (source.health as? SourceHealth.Ok)?.detail
            ?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.sources_add_addon_row_desc)
        SourceType.JIOSAAVN -> stringResource(R.string.sources_jiosaavn_desc)
        SourceType.YOUTUBE_MUSIC -> stringResource(R.string.sources_ytm_summary)
        else -> source.serverUrl
    }
    val capLabel = when (source.type) {
        SourceType.ADDON -> stringResource(R.string.sources_addon_cap)
        SourceType.JIOSAAVN -> stringResource(R.string.sources_jiosaavn_cap)
        SourceType.YOUTUBE_MUSIC -> stringResource(R.string.sources_cap_lossy)
        else -> stringResource(R.string.sources_cap_lossless)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = source.type != SourceType.JIOSAAVN, onClick = onEdit)
            .padding(
                start = SonvraSpacing.Medium,
                end = SonvraSpacing.Small,
                top = SonvraSpacing.Medium,
                bottom = SonvraSpacing.Medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(24.dp),
        )
        TonalIconBadge(
            icon = badgeIcon,
            containerColor = badgeBg,
            contentColor = badgeFg,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = SonvraSpacing.ExtraSmall),
            ) {
                if (source.type != SourceType.YOUTUBE_MUSIC && source.type != SourceType.JIOSAAVN) {
                    HealthChip(source.health, busy)
                }
                CapabilityChip(capLabel)
            }
        }
        Spacer(Modifier.width(SonvraSpacing.Small))
        Switch(checked = source.enabled, onCheckedChange = onToggle)
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.sources_menu),
            )
        }
        if (menuOpen) {
            ExpressiveActionSheet(
                onDismiss = { menuOpen = false },
                title = title,
                actions = buildList {
                    if (source.type == SourceType.SUBSONIC) {
                        add(
                            ExpressiveMenuAction(
                                label = stringResource(R.string.sources_browse),
                                icon = Icons.Filled.Search,
                                onClick = onBrowse,
                            ),
                        )
                    }
                    add(
                        ExpressiveMenuAction(
                            label = stringResource(R.string.sources_test),
                            icon = Icons.Filled.Refresh,
                            onClick = onTest,
                        ),
                    )
                    add(
                        ExpressiveMenuAction(
                            label = stringResource(R.string.sources_move_up),
                            icon = Icons.Filled.ArrowUpward,
                            enabled = canMoveUp,
                            onClick = onMoveUp,
                        ),
                    )
                    add(
                        ExpressiveMenuAction(
                            label = stringResource(R.string.sources_move_down),
                            icon = Icons.Filled.ArrowDownward,
                            enabled = canMoveDown,
                            onClick = onMoveDown,
                        ),
                    )
                    add(
                        ExpressiveMenuAction(
                            label = stringResource(R.string.sources_delete),
                            icon = Icons.Filled.Delete,
                            destructive = true,
                            onClick = onDelete,
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun HealthChip(health: SourceHealth, busy: Boolean) {
    val label = when {
        busy -> stringResource(R.string.sources_health_checking)
        health is SourceHealth.Ok -> stringResource(R.string.sources_health_ok)
        health is SourceHealth.Rejected -> stringResource(R.string.sources_health_rejected)
        else -> stringResource(R.string.sources_health_unreachable)
    }
    MetaPill(label)
}

@Composable
private fun CapabilityChip(label: String) {
    MetaPill(label)
}

/** Informational tonal pill; reads as one unit with the source row. */
@Composable
private fun MetaPill(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier
            .clip(SonvraShapes.Pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(
                horizontal = SonvraSpacing.Small,
                vertical = SonvraSpacing.ExtraSmall,
            ),
    )
}

@Composable
private fun SourceTestDialog(
    sourceName: String,
    result: ConnectionTest,
    onConfirmPin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(sourceName.ifBlank { stringResource(R.string.sources_title) }) },
        text = {
            Column {
                Text(connectionTestText(result))
                if (result is ConnectionTest.NeedsPin) {
                    Text(
                        text = stringResource(
                            if (result.changed) {
                                R.string.sources_pin_changed_body
                            } else {
                                R.string.sources_pin_new_body
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = SonvraSpacing.Small),
                    )
                }
            }
        },
        confirmButton = {
            if (result is ConnectionTest.NeedsPin) {
                TextButton(onClick = { onConfirmPin(result.fingerprint) }) {
                    Text(stringResource(R.string.sources_pin_trust))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
        dismissButton = if (result is ConnectionTest.NeedsPin) {
            {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun SourceEditorDialog(
    state: SourceEditorState,
    onChange: ((SourceEditorState) -> SourceEditorState) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    onConfirmPin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val error = state.error
    val isAddon = state.type == SourceType.ADDON
    AlertDialog(
        onDismissRequest = { if (!state.saving) onDismiss() },
        shape = SonvraShapes.Panel,
        title = {
            Text(
                text = stringResource(
                    when {
                        isAddon && state.id == null -> R.string.sources_add_addon_title
                        state.id == null -> R.string.sources_add_title
                        else -> R.string.sources_edit_title
                    },
                ),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Medium),
            ) {
                if (isAddon) {
                    Text(
                        text = stringResource(R.string.sources_add_addon_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (error != null) {
                    Surface(
                        shape = SonvraShapes.Small,
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = sourceErrorText(error),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(SonvraSpacing.Small),
                        )
                    }
                }
                state.test?.let { result ->
                    val ok = result is ConnectionTest.Ok
                    Surface(
                        shape = SonvraShapes.Small,
                        color = if (ok) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ) {
                        Column(modifier = Modifier.padding(SonvraSpacing.Small)) {
                            Text(
                                text = connectionTestText(result),
                                color = if (ok) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (result is ConnectionTest.NeedsPin) {
                                Text(
                                    text = stringResource(R.string.sources_pin_new_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (isAddon) {
                    OutlinedTextField(
                        value = state.serverUrl,
                        onValueChange = { value ->
                            onChange { it.copy(serverUrl = value) }
                        },
                        label = { Text(stringResource(R.string.sources_addon_url_label)) },
                        placeholder = { Text("https://my-addon.example.com") },
                        singleLine = true,
                        shape = SonvraShapes.Card,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.displayName,
                        onValueChange = { value ->
                            onChange { it.copy(displayName = value) }
                        },
                        label = { Text(stringResource(R.string.sources_addon_name_optional)) },
                        singleLine = true,
                        shape = SonvraShapes.Card,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SwitchRow(
                        title = stringResource(R.string.sources_allow_cleartext),
                        description = stringResource(R.string.sources_allow_cleartext_desc),
                        checked = state.allowCleartext,
                        onCheckedChange = { value ->
                            onChange { it.copy(allowCleartext = value) }
                        },
                    )
                } else {
                    Text(
                        text = stringResource(
                            when (state.type) {
                                SourceType.YOUTUBE_MUSIC -> R.string.sources_type_youtube_music
                                SourceType.JIOSAAVN -> R.string.sources_type_jiosaavn
                                else -> R.string.sources_type_subsonic
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    OutlinedTextField(
                        value = state.displayName,
                        onValueChange = { value ->
                            onChange { it.copy(displayName = value) }
                        },
                        label = { Text(stringResource(R.string.sources_field_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (state.type == SourceType.YOUTUBE_MUSIC) {
                        Text(
                            text = stringResource(R.string.sources_ytm_legal),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (state.type == SourceType.SUBSONIC) {
                        OutlinedTextField(
                            value = state.serverUrl,
                            onValueChange = { value ->
                                onChange { it.copy(serverUrl = value) }
                            },
                            label = { Text(stringResource(R.string.sources_field_url)) },
                            placeholder = { Text("https://music.example.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.username,
                            onValueChange = { value ->
                                onChange { it.copy(username = value) }
                            },
                            label = { Text(stringResource(R.string.sources_field_username)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.password,
                            onValueChange = { value ->
                                onChange { it.copy(password = value) }
                            },
                            label = {
                                Text(
                                    stringResource(
                                        if (state.hasStoredPassword) {
                                            R.string.sources_field_password_keep
                                        } else {
                                            R.string.sources_field_password
                                        },
                                    ),
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        SwitchRow(
                            title = stringResource(R.string.sources_allow_self_signed),
                            description = stringResource(R.string.sources_allow_self_signed_desc),
                            checked = state.allowSelfSigned,
                            onCheckedChange = { value ->
                                onChange { it.copy(allowSelfSigned = value) }
                            },
                        )
                        SwitchRow(
                            title = stringResource(R.string.sources_allow_cleartext),
                            description = stringResource(R.string.sources_allow_cleartext_desc),
                            checked = state.allowCleartext,
                            onCheckedChange = { value ->
                                onChange { it.copy(allowCleartext = value) }
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (state.test is ConnectionTest.NeedsPin) {
                Button(onClick = onConfirmPin, shape = SonvraShapes.Pill) {
                    Text(stringResource(R.string.sources_pin_trust))
                }
            } else {
                Button(
                    onClick = onSave,
                    enabled = !state.saving && !state.testing,
                    shape = SonvraShapes.Pill,
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall)) {
                FilledTonalButton(
                    onClick = onTest,
                    enabled = !state.saving && !state.testing,
                    shape = SonvraShapes.Pill,
                ) {
                    Text(stringResource(R.string.sources_test_short))
                }
                TextButton(onClick = onDismiss, enabled = !state.saving) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = SonvraSpacing.ExtraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Preview(showBackground = true)
@Composable
private fun SourcesContentPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        SourcesContent(
            sources = listOf(
                SourceConfig(
                    id = "1",
                    type = SourceType.SUBSONIC,
                    displayName = "Home Navidrome",
                    serverUrl = "https://music.example.com",
                    username = "listener",
                    health = SourceHealth.Ok("Navidrome 0.58"),
                ),
                SourceConfig(
                    id = "2",
                    type = SourceType.SUBSONIC,
                    displayName = "Practice server",
                    serverUrl = "https://practice.example.com",
                    username = "test",
                    enabled = false,
                    health = SourceHealth.Rejected("Wrong username or password"),
                ),
            ),
            busyId = null,
            tests = emptyMap(),
            onBack = {},
            onAdd = {},
            onAddAddon = {},
            onEdit = {},
            onTest = {},
            onDismissTest = {},
            onToggle = { _, _ -> },
            onMove = { _, _ -> },
            onDelete = {},
            onBrowse = {},
            onConfirmPin = { _, _ -> },
        )
    }
}


