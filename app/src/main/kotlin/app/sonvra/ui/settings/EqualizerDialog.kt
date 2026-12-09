package app.sonvra.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.domain.EqualizerBands
import app.sonvra.core.domain.EqualizerPreset

/**
 * Equalizer sheet: on/off, the built-in tone presets, and one slider per user
 * band. Slider changes are committed when the finger lifts so the effect is
 * reconfigured once per adjustment instead of on every pixel.
 */
@Composable
fun EqualizerDialog(
    settings: AppSettings,
    supported: Boolean?,
    onEnabledChange: (Boolean) -> Unit,
    onPresetChange: (EqualizerPreset) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val available = supported != false
    var gains by remember(settings.equalizerGainsDb) {
        mutableStateOf(settings.equalizerGainsDb)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_equalizer)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_equalizer_enabled),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.settings_equalizer_enabled_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.equalizerEnabled,
                        onCheckedChange = onEnabledChange,
                        enabled = available,
                    )
                }

                if (!available) {
                    Text(
                        text = stringResource(R.string.settings_equalizer_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Text(
                    text = stringResource(R.string.settings_equalizer_preset),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = SonvraSpacing.Small),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
                ) {
                    EqualizerPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.equalizerPreset == preset,
                            onClick = { onPresetChange(preset) },
                            enabled = available,
                            label = { Text(preset.label()) },
                            shape = SonvraShapes.Pill,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                EqualizerBands.AnchorFrequenciesHz.forEachIndexed { index, frequency ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = bandLabel(frequency),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(
                                    R.string.equalizer_gain_db,
                                    gains.getOrElse(index) { 0f },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                            )
                        }
                        Slider(
                            value = gains.getOrElse(index) { 0f },
                            onValueChange = { value ->
                                gains = gains.toMutableList().also { it[index] = value }
                            },
                            onValueChangeFinished = { onBandChange(index, gains[index]) },
                            enabled = available && settings.equalizerEnabled,
                            valueRange = EqualizerBands.MinGainDb..EqualizerBands.MaxGainDb,
                            steps = 23,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 32.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_equalizer_done))
            }
        },
        shape = SonvraShapes.Panel,
    )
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
