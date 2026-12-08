@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.designsystem.theme.spatialSpec

/**
 * Big expressive screen title with an optional subtitle and trailing actions.
 * The title is one line so it never pushes content off a compact screen.
 */
@Composable
fun ExpressiveHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleStyle: TextStyle = MaterialTheme.typography.displaySmallEmphasized,
    leading: (@Composable () -> Unit)? = null,
    statusBarInset: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (statusBarInset) {
                    Modifier.windowInsetsPadding(WindowInsets.statusBars)
                } else {
                    Modifier
                },
            )
            .padding(
                start = SonvraSpacing.Large,
                end = SonvraSpacing.Medium,
                top = SonvraSpacing.Small,
                bottom = SonvraSpacing.ExtraSmall,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(SonvraSpacing.Medium))
            }
            Text(
                text = title,
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Spacer(Modifier.width(SonvraSpacing.Small))
            trailing()
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 48dp circular tonal action with Material 3 Expressive circle -> rounded-square
 * spring morph on press.
 */
@Composable
fun TonalCircleAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        shapes = IconButtonShapes(
            shape = CircleShape,
            pressedShape = SonvraShapes.Small,
        ),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (active) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            contentColor = if (active) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        ),
        modifier = modifier.size(SonvraSizes.TopBarAction),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Circular press-morphing back button plus bold title, for sub-screens. */
@Composable
fun ExpressiveTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    statusBarInset: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (statusBarInset) {
                    Modifier.windowInsetsPadding(WindowInsets.statusBars)
                } else {
                    Modifier
                },
            )
            .padding(
                start = SonvraSpacing.Medium,
                end = SonvraSpacing.Medium,
                top = SonvraSpacing.Small,
                bottom = SonvraSpacing.Small,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TonalCircleAction(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.action_back),
            onClick = onBack,
        )
        Spacer(Modifier.width(SonvraSpacing.Medium))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        actions()
    }
}

/**
 * One sculpted card in a grouped column. Callers pass [shape] from
 * `groupedItemShape(index, count)` so outer rows get 24dp corners and inner
 * seams stay a crisp 6dp across a 2dp gap.
 */
@Composable
fun SegmentedCard(
    modifier: Modifier = Modifier,
    shape: Shape = SonvraShapes.Card,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = shape,
        color = color,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

/** Grouped container used for a settings or results section. */
@Composable
fun SegmentedGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
        content = content,
    )
}

/**
 * Expressive filter tabs: unselected chips stay structured rounded rectangles
 * (14dp) and spring-morph into full circular pills when selected.
 */
@Composable
fun PillTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.Small),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val cornerRadius by animateDpAsState(
                targetValue = if (selected) 24.dp else 14.dp,
                animationSpec = spatialSpec(),
                label = "pillTabCorner",
            )
            val container by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = effectsSpec(),
                label = "pillTabContainer",
            )
            val content by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = effectsSpec(),
                label = "pillTabContent",
            )
            Box(
                modifier = Modifier
                    .heightIn(min = SonvraSizes.TouchTarget)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(container)
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = content,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Circular tonal icon tile: the left anchor of a settings row. */
@Composable
fun TonalIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    TonalBadgeBox(containerColor = containerColor, modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Same tonal badge for brand marks that are painted, not vector icons. */
@Composable
fun TonalIconBadge(
    painter: Painter,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    TonalBadgeBox(containerColor = containerColor, modifier = modifier) {
        Icon(
            painter = painter,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun TonalBadgeBox(
    containerColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .size(SonvraSizes.Medium)
            .clip(SonvraShapes.Pill)
            .background(containerColor),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * Expressive tonal mood tile with a distinct Material 3 Expressive geometric
 * [badgeShape] holding the mood glyph in the bottom-end corner.
 */
@Composable
fun ExpressiveMoodTile(
    title: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeIndex: Int = 0,
) {
    val badgeShape = expressiveAccentShape(badgeIndex)
    Box(
        modifier = modifier
            .height(SonvraSizes.MoodTile)
            .clip(SonvraShapes.Tile)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(SonvraSpacing.Medium),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = contentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(0.68f),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(52.dp)
                .clip(badgeShape)
                .background(contentColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/** Cycles through signature Material 3 Expressive polygon shapes for focal badges. */
@Composable
fun expressiveAccentShape(index: Int): Shape = when (index.mod(8)) {
    0 -> MaterialShapes.Cookie9Sided.toShape()
    1 -> MaterialShapes.Clover4Leaf.toShape()
    2 -> MaterialShapes.SoftBurst.toShape()
    3 -> MaterialShapes.Sunny.toShape()
    4 -> MaterialShapes.Flower.toShape()
    5 -> MaterialShapes.Gem.toShape()
    6 -> MaterialShapes.Arch.toShape()
    else -> MaterialShapes.Puffy.toShape()
}

/** One entry rendered inside [ExpressiveActionSheet]. */
data class ExpressiveMenuAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
)

/**
 * Material 3 Expressive replacement for boxy overflow dropdown menus: a
 * sculpted modal bottom sheet with grouped tonal action cards, tonal icon
 * badges, and clear error-container styling for destructive actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveActionSheet(
    onDismiss: () -> Unit,
    actions: List<ExpressiveMenuAction>,
    title: String? = null,
    subtitle: String? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                    start = SonvraSpacing.Medium,
                    end = SonvraSpacing.Medium,
                    bottom = SonvraSpacing.Large,
                ),
        ) {
            if (!title.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SonvraSpacing.Small,
                            end = SonvraSpacing.Small,
                            bottom = SonvraSpacing.Medium,
                        ),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline)) {
                actions.forEachIndexed { index, action ->
                    val containerColor = if (action.destructive) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val contentColor = if (action.destructive) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    val badgeContainer = if (action.destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                    val badgeContent = if (action.destructive) {
                        MaterialTheme.colorScheme.onError
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = SonvraSizes.Large)
                            .clip(groupedItemShape(index, actions.size))
                            .background(containerColor)
                            .alpha(if (action.enabled) 1f else 0.38f)
                            .clickable(enabled = action.enabled) {
                                onDismiss()
                                action.onClick()
                            }
                            .padding(
                                horizontal = SonvraSpacing.Medium,
                                vertical = SonvraSpacing.Small,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(badgeContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                tint = badgeContent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(SonvraSpacing.Medium))
                        Text(
                            text = action.label,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
