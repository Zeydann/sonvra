@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.sonvra.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.playback.PlaybackStats

@Composable
fun StatsForNerdsSheet(
    stats: PlaybackStats,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        StatsContent(stats)
    }
}

@Composable
private fun StatsContent(stats: PlaybackStats) {
    val notReported = stringResource(R.string.stats_not_reported)
    val codecValue = stats.codec?.takeIf { it.isNotBlank() }
        ?: stats.mimeType?.takeIf { it.isNotBlank() }
        ?: notReported
    val sampleRateValue = stats.sampleRateHz?.let { "${it / 1000.0} kHz" }
    val streamLabel = stringResource(
        if (stats.transcoded) R.string.stats_transcoded else R.string.stats_original,
    )
    val rows = listOf(
        stringResource(R.string.stats_codec) to codecValue,
        stringResource(R.string.stats_bitrate) to (stats.bitrateKbps?.let { "$it kbps" } ?: notReported),
        stringResource(R.string.stats_sample_rate) to (sampleRateValue ?: notReported),
        stringResource(R.string.stats_bit_depth) to (stats.bitDepth?.let { "$it bit" } ?: notReported),
        stringResource(R.string.stats_stream) to streamLabel,
        stringResource(R.string.stats_lossless) to stringResource(
            if (stats.lossless) R.string.stats_yes else R.string.stats_no,
        ),
    )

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
            text = stringResource(R.string.stats_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
        )
        Text(
            text = stringResource(R.string.stats_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(SonvraSpacing.Medium))
        Row(
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (codecValue != notReported) {
                StatPill(
                    text = codecValue,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            if (sampleRateValue != null) {
                StatPill(
                    text = sampleRateValue,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            StatPill(
                text = if (stats.lossless) {
                    stringResource(R.string.stats_lossless)
                } else {
                    streamLabel
                },
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
        Spacer(Modifier.height(SonvraSpacing.Medium))
        Column(verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline)) {
            rows.forEachIndexed { index, (label, value) ->
                StatsRow(
                    label = label,
                    value = value,
                    shape = groupedItemShape(index, rows.size),
                )
            }
        }
        Text(
            text = stringResource(
                if (stats.fromPlayer) {
                    R.string.stats_note_player
                } else {
                    R.string.stats_note_source
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = SonvraSpacing.Medium),
        )
    }
}

@Composable
private fun StatPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = SonvraShapes.Pill,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun StatsRow(
    label: String,
    value: String,
    shape: Shape,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = SonvraSpacing.Medium, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun StatsForNerdsPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        StatsContent(
            PlaybackStats(
                sourceName = "Home Navidrome",
                codec = "flac",
                mimeType = "audio/flac",
                bitrateKbps = 1411,
                sampleRateHz = 44100,
                bitDepth = 16,
                lossless = true,
                transcoded = false,
                fromPlayer = true,
            ),
        )
    }
}
