package app.sonvra.core.designsystem.theme

import android.os.Build
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SonvraTheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    amoled: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        darkTheme -> SonvraDarkColorScheme
        else -> SonvraLightColorScheme
    }.let { scheme ->
        if (darkTheme && amoled) scheme.withAmoledSurfaces() else scheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = SonvraMotionScheme,
        shapes = SonvraMaterialShapes,
        typography = SonvraTypography,
        content = content,
    )
}
