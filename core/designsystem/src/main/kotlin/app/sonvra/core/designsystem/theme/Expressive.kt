package app.sonvra.core.designsystem.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme

/**
 * One expressive motion scheme for the whole app: spatial springs for movement
 * and effects springs for colour/opacity. Wired once in [SonvraTheme] so
 * individual screens never pick their own animation specs.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val SonvraMotionScheme: MotionScheme = MotionScheme.expressive()
