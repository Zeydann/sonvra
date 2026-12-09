@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.ReleaseInfo
import app.sonvra.core.domain.SemanticVersion
import app.sonvra.core.domain.UpdateConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateAvailableCard(
    release: ReleaseInfo,
    onDismiss: () -> Unit,
    onSkipVersion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val safeUrl = release.htmlUrl.takeIf(UpdateConfig::isAllowedReleaseUrl)

    Surface(
        shape = SonvraShapes.Card,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.Small),
    ) {
        Column(modifier = Modifier.padding(SonvraSpacing.Medium)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TonalIconBadge(
                    icon = Icons.Filled.SystemUpdate,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.width(SonvraSpacing.Medium))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            R.string.update_available_title,
                            release.version.versionName,
                        ),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(SonvraSizes.TouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.update_dismiss_cd),
                    )
                }
            }

            if (release.notes.isNotBlank()) {
                Spacer(Modifier.height(SonvraSpacing.Small))
                Text(
                    text = release.notes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 10,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(SonvraSpacing.Medium))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall),
            ) {
                Button(
                    onClick = {
                        if (safeUrl != null) {
                            uriHandler.openUri(safeUrl)
                        }
                    },
                    enabled = safeUrl != null,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
                ) {
                    Text(stringResource(R.string.update_download))
                }
                TextButton(
                    onClick = { onSkipVersion(release.version.versionName) },
                    modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
                ) {
                    Text(stringResource(R.string.update_skip_version))
                }
            }
        }
    }
}

private val previewRelease = ReleaseInfo(
    version = SemanticVersion(0, 2, 0),
    htmlUrl = "${UpdateConfig.RELEASE_PAGE_PREFIX}tag/v0.2.0",
    notes = "Player: Add interactive wavy seekbar to floating mini player\nSettings: Add equalizer with tone presets",
)

@Preview(showBackground = true)
@Composable
private fun UpdateAvailableCardLightPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            UpdateAvailableCard(
                release = previewRelease,
                onDismiss = {},
                onSkipVersion = {},
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF131318)
@Composable
private fun UpdateAvailableCardDarkPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            UpdateAvailableCard(
                release = previewRelease,
                onDismiss = {},
                onSkipVersion = {},
            )
        }
    }
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun UpdateAvailableCardLargeFontPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            UpdateAvailableCard(
                release = previewRelease,
                onDismiss = {},
                onSkipVersion = {},
            )
        }
    }
}
