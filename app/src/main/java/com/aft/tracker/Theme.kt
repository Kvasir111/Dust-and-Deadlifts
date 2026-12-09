package com.aft.tracker

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Phosphor is an accent surface, paired with dark ink. Text on white uses a deeper green.
private val LightColors = lightColorScheme(
    primary = Color(0xFF006C35), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCFFE7), onPrimaryContainer = Color(0xFF064323),
    secondary = Color(0xFF795719), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEDC9), onSecondaryContainer = Color(0xFF563C0B),
    tertiary = Color(0xFF006C35), onTertiary = Color.White,
    tertiaryContainer = Color(0xFF98FFB5), onTertiaryContainer = Color(0xFF082C17),
    background = Color(0xFFF3F6F4), onBackground = Color(0xFF111E17),
    surface = Color.White, onSurface = Color(0xFF111E17),
    surfaceVariant = Color(0xFFE8EFEA), onSurfaceVariant = Color(0xFF4C5F53),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8FBF9),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEDF3EF), surfaceContainerHighest = Color(0xFFE5EDE8),
    outline = Color(0xFF718477), outlineVariant = Color(0xFFD7E2DA),
    inverseSurface = Color(0xFF15231A), inverseOnSurface = Color(0xFFF1FFF5), inversePrimary = Color(0xFF98FFB5),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002), surfaceTint = Color(0xFF006C35)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF98FFB5), onPrimary = Color(0xFF082C17),
    primaryContainer = Color(0xFF163C25), onPrimaryContainer = Color(0xFFB6FFD0),
    secondary = Color(0xFFECC779), onSecondary = Color(0xFF3C2B0A),
    secondaryContainer = Color(0xFF433516), onSecondaryContainer = Color(0xFFFFE5AC),
    tertiary = Color(0xFF98FFB5), onTertiary = Color(0xFF082C17),
    tertiaryContainer = Color(0xFF98FFB5), onTertiaryContainer = Color(0xFF082C17),
    background = Color(0xFF0B110E), onBackground = Color(0xFFF0F8F2),
    surface = Color(0xFF101A14), onSurface = Color(0xFFF0F8F2),
    surfaceVariant = Color(0xFF24382B), onSurfaceVariant = Color(0xFFB0C5B6),
    surfaceContainerLowest = Color(0xFF080E0A), surfaceContainerLow = Color(0xFF101A14),
    surfaceContainer = Color(0xFF142019), surfaceContainerHigh = Color(0xFF1D2C22), surfaceContainerHighest = Color(0xFF293A2E),
    outline = Color(0xFF82998A), outlineVariant = Color(0xFF334A3B),
    inverseSurface = Color(0xFFE7F2EA), inverseOnSurface = Color(0xFF17261C), inversePrimary = Color(0xFF006C35),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6), surfaceTint = Color(0xFF98FFB5)
)

private val TrackerTypography = Typography().let { base ->
    Typography(
        displayMedium = base.displayMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 48.sp, letterSpacing = (-1).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 1.sp)
    )
}

@Composable
internal fun TrackerTheme(appearance: AppearanceMode = AppearanceMode.AUTOMATIC, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (appearance.isDark(isSystemInDarkTheme())) DarkColors else LightColors,
        typography = TrackerTypography,
        shapes = Shapes(extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(20.dp)),
        content = content
    )
}
