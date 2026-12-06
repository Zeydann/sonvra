package app.sonvra.core.designsystem.component

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Expressive loading indicator (shape-morphing) with the app's colour role.
 * Kept here so the experimental opt-in lives in one place.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SonvraLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    LoadingIndicator(modifier = modifier, color = color)
}
