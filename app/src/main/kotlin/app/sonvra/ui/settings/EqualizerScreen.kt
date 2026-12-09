@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package app.sonvra.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.core.domain.EqualizerBands
import app.sonvra.core.domain.EqualizerPreset
import app.sonvra.ui.components.ExpressiveTopBar
import app.sonvra.ui.components.SegmentedCard
import app.sonvra.ui.components.SegmentedGroup
import app.sonvra.ui.components.TonalCircleAction
import kotlin.math.abs

/**
 * Full-screen Material 3 Expressive equalizer: master toggle card, live spring-animated
 * frequency curve, morphing preset chips, and sculpted grouped tone-band sliders.
 * Slider changes are committed when the finger lifts so the audio effect is reconfigured
 * once per adjustment instead of on every drag event.
 */
@Composable
fun EqualizerScreen(
    settings: AppSettings,
    supported: Boolean?,
    onEnabledChange: (Boolean) -> Unit,
    onPresetChange: (EqualizerPreset) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onBack: () -> Unit,
) {
    val available = supported != false
    val active = available && settings.equalizerEnabled
    var gains by remember(settings.equalizerGainsDb) {
        mutableStateOf(settings.equalizerGainsDb)
    }
    val canReset = available && (
        settings.equalizerPreset != EqualizerPreset.FLAT ||
            gains.any { abs(it) >= 0.05f }
        )

    Column(modifier = Modifier.fillMaxSize()) {
        ExpressiveTopBar(
            title = stringResource(R.string.settings_equalizer),
            onBack = onBack,
            actions = {
                TonalCircleAction(
                    icon = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.settings_equalizer_reset),
                    onClick = { onPresetChange(EqualizerPreset.FLAT) },
                    enabled = canReset,
                )
            },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = SonvraSpacing.Medium,
                    end = SonvraSpacing.Medium,
                    top = SonvraSpacing.Small,
                    bottom = SonvraSpacing.ExtraLarge,
                ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Medium),
        ) {
            EqualizerHeroToggleCard(
                enabled = settings.equalizerEnabled,
                available = available,
                onEnabledChange = onEnabledChange,
            )

            if (!available) {
                UnavailableBanner()
            }

            FrequencyCurveCard(
                gains = gains,
                presetLabel = settings.equalizerPreset.label(),
                active = active,
            )

            Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small)) {
                Text(
                    text = stringResource(R.string.settings_equalizer_preset),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        start = SonvraSpacing.Small,
                        top = SonvraSpacing.ExtraSmall,
                    ),
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
                ) {
                    EqualizerPreset.entries.forEach { preset ->
                        PresetMorphChip(
                            label = preset.label(),
                            selected = settings.equalizerPreset == preset,
                            enabled = available,
                            onClick = { onPresetChange(preset) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small)) {
                Text(
                    text = stringResource(R.string.settings_equalizer_bands),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        start = SonvraSpacing.Small,
                        top = SonvraSpacing.ExtraSmall,
                    ),
                )
                val bandCount = EqualizerBands.AnchorFrequenciesHz.size
                SegmentedGroup {
                    EqualizerBands.AnchorFrequenciesHz.forEachIndexed { index, frequency ->
                        val gain = gains.getOrElse(index) { 0f }
                        BandSliderCard(
                            frequencyLabel = bandLabel(frequency),
                            gainDb = gain,
                            enabled = active,
                            shape = groupedItemShape(index, bandCount),
                            onValueChange = { value ->
                                gains = gains.toMutableList().also { it[index] = value }
                            },
                            onValueChangeFinished = {
                                onBandChange(index, gains.getOrElse(index) { 0f })
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerHeroToggleCard(
    enabled: Boolean,
    available: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    val active = available && enabled
    val containerColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = effectsSpec(),
        label = "eqHeroContainer",
    )
    val titleColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = effectsSpec(),
        label = "eqHeroTitle",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec(),
        label = "eqHeroSubtitle",
    )
    val badgeContainer by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = effectsSpec(),
        label = "eqHeroBadgeBg",
    )
    val badgeContent by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec(),
        label = "eqHeroBadgeFg",
    )
    val badgeShape = if (active) {
        MaterialShapes.SoftBurst.toShape()
    } else {
        MaterialShapes.Cookie9Sided.toShape()
    }

    Surface(
        shape = SonvraShapes.Hero,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SonvraSizes.ExtraLarge)
                .toggleable(
                    value = enabled,
                    enabled = available,
                    role = Role.Switch,
                    onValueChange = onEnabledChange,
                )
                .padding(
                    horizontal = SonvraSpacing.Medium,
                    vertical = SonvraSpacing.Medium,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(SonvraSizes.Medium)
                    .clip(badgeShape)
                    .background(badgeContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Equalizer,
                    contentDescription = null,
                    tint = badgeContent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(SonvraSpacing.Medium))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
            ) {
                Text(
                    text = stringResource(R.string.settings_equalizer_enabled),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.settings_equalizer_enabled_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(SonvraSpacing.Small))
            Switch(
                checked = enabled,
                onCheckedChange = null,
                enabled = available,
            )
        }
    }
}

@Composable
private fun UnavailableBanner() {
    Surface(
        shape = SonvraShapes.Card,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SonvraSpacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(SonvraSizes.Glyph),
            )
            Text(
                text = stringResource(R.string.settings_equalizer_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun FrequencyCurveCard(
    gains: List<Float>,
    presetLabel: String,
    active: Boolean,
) {
    val animatedGains = List(EqualizerBands.AnchorFrequenciesHz.size) { index ->
        animateFloatAsState(
            targetValue = gains.getOrElse(index) { 0f },
            animationSpec = spatialSpec(),
            label = "eqCurveGain$index",
        ).value
    }
    val lineColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = effectsSpec(),
        label = "eqCurveLine",
    )
    val badgeBg by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = effectsSpec(),
        label = "eqPresetPillBg",
    )
    val badgeFg by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec(),
        label = "eqPresetPillFg",
    )
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val zeroLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    Surface(
        shape = SonvraShapes.Hero,
        color = surfaceColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SonvraSpacing.Medium),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_equalizer_curve),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = SonvraShapes.Pill,
                    color = badgeBg,
                ) {
                    Text(
                        text = presetLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeFg,
                        maxLines = 1,
                        modifier = Modifier.padding(
                            horizontal = 12.dp,
                            vertical = 6.dp,
                        ),
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp),
            ) {
                val horizontalPadding = 16.dp.toPx()
                val verticalPadding = 14.dp.toPx()
                val usableWidth = (size.width - horizontalPadding * 2).coerceAtLeast(1f)
                val usableHeight = (size.height - verticalPadding * 2).coerceAtLeast(1f)
                val minDb = EqualizerBands.MinGainDb
                val maxDb = EqualizerBands.MaxGainDb
                val spanDb = maxDb - minDb

                fun yFor(db: Float): Float {
                    val normalized = ((db - minDb) / spanDb).coerceIn(0f, 1f)
                    return verticalPadding + usableHeight * (1f - normalized)
                }

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                for (guideDb in listOf(6f, -6f)) {
                    val y = yFor(guideDb)
                    drawLine(
                        color = guideColor,
                        start = Offset(horizontalPadding, y),
                        end = Offset(size.width - horizontalPadding, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect,
                    )
                }
                val zeroY = yFor(0f)
                drawLine(
                    color = zeroLineColor,
                    start = Offset(horizontalPadding, zeroY),
                    end = Offset(size.width - horizontalPadding, zeroY),
                    strokeWidth = 1.dp.toPx(),
                )

                val points = animatedGains.mapIndexed { index, db ->
                    val fraction = if (animatedGains.size > 1) {
                        index.toFloat() / (animatedGains.size - 1)
                    } else {
                        0.5f
                    }
                    Offset(
                        x = horizontalPadding + usableWidth * fraction,
                        y = yFor(db),
                    )
                }

                if (points.size >= 2) {
                    val curvePath = Path().apply {
                        moveTo(points.first().x, points.first().y)
                        for (i in 0 until points.lastIndex) {
                            val p0 = points[i]
                            val p1 = points[i + 1]
                            val midX = (p0.x + p1.x) / 2f
                            cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                        }
                    }

                    val fillPath = Path().apply {
                        addPath(curvePath)
                        lineTo(points.last().x, zeroY)
                        lineTo(points.first().x, zeroY)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lineColor.copy(alpha = if (active) 0.24f else 0.10f),
                                lineColor.copy(alpha = 0.02f),
                            ),
                            startY = verticalPadding,
                            endY = size.height - verticalPadding,
                        ),
                    )
                    drawPath(
                        path = curvePath,
                        color = lineColor,
                        style = Stroke(
                            width = 3.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }

                val outerRadius = 6.dp.toPx()
                val innerRadius = 3.5.dp.toPx()
                points.forEach { point ->
                    drawCircle(
                        color = surfaceColor,
                        radius = outerRadius,
                        center = point,
                    )
                    drawCircle(
                        color = lineColor,
                        radius = innerRadius,
                        center = point,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SonvraSpacing.ExtraSmall),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                EqualizerBands.AnchorFrequenciesHz.forEach { frequency ->
                    Text(
                        text = compactBandLabel(frequency),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetMorphChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) 24.dp else 14.dp,
        animationSpec = spatialSpec(),
        label = "eqPresetCorner",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = effectsSpec(),
        label = "eqPresetContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec(),
        label = "eqPresetContent",
    )

    Row(
        modifier = Modifier
            .heightIn(min = SonvraSizes.Small)
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor)
            .alpha(if (enabled) 1f else 0.45f)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AnimatedVisibility(visible = selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun BandSliderCard(
    frequencyLabel: String,
    gainDb: Float,
    enabled: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val boosted = enabled && abs(gainDb) >= 0.05f
    val chipBg by animateColorAsState(
        targetValue = if (boosted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = effectsSpec(),
        label = "eqBandChipBg",
    )
    val chipFg by animateColorAsState(
        targetValue = if (boosted) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec(),
        label = "eqBandChipFg",
    )

    SegmentedCard(shape = shape) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.52f)
                .padding(
                    start = SonvraSpacing.Medium,
                    end = SonvraSpacing.Medium,
                    top = SonvraSpacing.Medium,
                    bottom = SonvraSpacing.Small,
                ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = frequencyLabel,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = SonvraShapes.Pill,
                    color = chipBg,
                ) {
                    Text(
                        text = stringResource(R.string.equalizer_gain_db, gainDb),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = chipFg,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Slider(
                value = gainDb,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                enabled = enabled,
                valueRange = EqualizerBands.MinGainDb..EqualizerBands.MaxGainDb,
                steps = 23,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp),
            )
        }
    }
}

@Composable
private fun bandLabel(frequencyHz: Int): String = stringResource(
    when (frequencyHz) {
        60 -> R.string.equalizer_band_60
        230 -> R.string.equalizer_band_230
        910 -> R.string.equalizer_band_910
        3_600 -> R.string.equalizer_band_3600
        else -> R.string.equalizer_band_14000
    },
)

private fun compactBandLabel(frequencyHz: Int): String = when (frequencyHz) {
    60 -> "60"
    230 -> "230"
    910 -> "910"
    3_600 -> "3.6k"
    else -> "14k"
}

@Composable
internal fun EqualizerPreset.label(): String = stringResource(
    when (this) {
        EqualizerPreset.FLAT -> R.string.equalizer_preset_flat
        EqualizerPreset.BASS_BOOST -> R.string.equalizer_preset_bass
        EqualizerPreset.TREBLE -> R.string.equalizer_preset_treble
        EqualizerPreset.ROCK -> R.string.equalizer_preset_rock
        EqualizerPreset.POP -> R.string.equalizer_preset_pop
        EqualizerPreset.JAZZ -> R.string.equalizer_preset_jazz
        EqualizerPreset.CLASSICAL -> R.string.equalizer_preset_classical
        EqualizerPreset.VOCAL -> R.string.equalizer_preset_vocal
        EqualizerPreset.CUSTOM -> R.string.equalizer_preset_custom
    },
)

@Preview(showBackground = true)
@Composable
private fun EqualizerScreenPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        EqualizerScreen(
            settings = AppSettings(
                equalizerEnabled = true,
                equalizerPreset = EqualizerPreset.BASS_BOOST,
                equalizerGainsDb = EqualizerPreset.BASS_BOOST.gainsDb,
            ),
            supported = true,
            onEnabledChange = {},
            onPresetChange = {},
            onBandChange = { _, _ -> },
            onBack = {},
        )
    }
}
