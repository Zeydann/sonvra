package app.sonvra.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.playback.PlaybackStats

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsForNerdsSheet(
    stats: PlaybackStats,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        StatsContent(stats)
    }
}

@Composable
private fun StatsContent(stats: PlaybackStats) {
    val notReported = stringResource(R.string.stats_not_reported)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(R.string.stats_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        StatsRow(
            label = stringResource(R.string.stats_source),
            value = stats.sourceName.ifBlank { notReported },
        )
        StatsRow(
            label = stringResource(R.string.stats_codec),
            value = stats.codec?.takeIf { it.isNotBlank() }
                ?: stats.mimeType?.takeIf { it.isNotBlank() }
                ?: notReported,
        )
        StatsRow(
            label = stringResource(R.string.stats_bitrate),
            value = stats.bitrateKbps?.let { "$it kbps" } ?: notReported,
        )
        StatsRow(
            label = stringResource(R.string.stats_sample_rate),
            value = stats.sampleRateHz?.let { "${it / 1000.0} kHz" } ?: notReported,
        )
        StatsRow(
            label = stringResource(R.string.stats_bit_depth),
            value = stats.bitDepth?.let { "$it bit" } ?: notReported,
        )
        StatsRow(
            label = stringResource(R.string.stats_stream),
            value = stringResource(
                if (stats.transcoded) R.string.stats_transcoded else R.string.stats_original,
            ),
        )
        StatsRow(
            label = stringResource(R.string.stats_lossless),
            value = stringResource(if (stats.lossless) R.string.stats_yes else R.string.stats_no),
        )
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
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun StatsRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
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
