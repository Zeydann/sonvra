@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Material 3 Expressive typography scale: strong editorial contrast between
 * bold, tight-tracked display/headline/title styles and calm readable body
 * text, so screen titles and focal controls carry immediate visual energy.
 */
private val BaseTypography = Typography()

val SonvraTypography: Typography = BaseTypography.copy(
    displaySmall = BaseTypography.displaySmall.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    displaySmallEmphasized = BaseTypography.displaySmallEmphasized.copy(
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = BaseTypography.headlineMedium.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    headlineMediumEmphasized = BaseTypography.headlineMediumEmphasized.copy(
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = BaseTypography.headlineSmall.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    headlineSmallEmphasized = BaseTypography.headlineSmallEmphasized.copy(
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = BaseTypography.titleLarge.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.15).sp,
    ),
    titleLargeEmphasized = BaseTypography.titleLargeEmphasized.copy(
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.2).sp,
    ),
    titleMediumEmphasized = BaseTypography.titleMediumEmphasized.copy(
        fontWeight = FontWeight.Bold,
    ),
    titleSmallEmphasized = BaseTypography.titleSmallEmphasized.copy(
        fontWeight = FontWeight.Bold,
    ),
    labelLargeEmphasized = BaseTypography.labelLargeEmphasized.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.2.sp,
    ),
)
