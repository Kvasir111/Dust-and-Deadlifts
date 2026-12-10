package com.aft.tracker

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import java.time.LocalDate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontSynthesis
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

// Single-weight brand face: preserve its drawn stencil instead of synthesizing bold.
private val HeadingFont = FontFamily(Font(R.font.gimme_danger))
private fun TextStyle.brandHeading() = copy(
    fontFamily = HeadingFont,
    // Its drawn bounds are almost twice the em; normalize visual size to the role.
    fontSize = fontSize * 0.65f,
    fontWeight = FontWeight.Normal,
    fontSynthesis = FontSynthesis.None
)

private val TrackerTypography = Typography().let { base ->
    Typography(
        displayMedium = base.displayMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 52.sp, letterSpacing = 0.sp),
        headlineLarge = base.headlineLarge.brandHeading(),
        headlineMedium = base.headlineMedium.brandHeading().copy(letterSpacing = 0.sp),
        headlineSmall = base.headlineSmall.brandHeading(),
        titleLarge = base.titleLarge.brandHeading(),
        headlineLargeEmphasized = base.headlineLargeEmphasized.brandHeading(),
        headlineMediumEmphasized = base.headlineMediumEmphasized.brandHeading(),
        headlineSmallEmphasized = base.headlineSmallEmphasized.brandHeading(),
        titleLargeEmphasized = base.titleLargeEmphasized.brandHeading(),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 1.sp)
    )
}

internal fun seasonalColors(dark: Boolean, holiday: Holiday?): ColorScheme {
    val base = if (dark) DarkColors else LightColors
    return when (holiday) {
        Holiday.CHRISTMAS -> if (dark) base.copy(
            secondary = Color(0xFFFFB4B0), onSecondary = Color(0xFF590D16),
            secondaryContainer = Color(0xFF5B1823), onSecondaryContainer = Color(0xFFFFDAD9),
            tertiary = Color(0xFFFFB4B0), onTertiary = Color(0xFF590D16),
            tertiaryContainer = Color(0xFF5B1823), onTertiaryContainer = Color(0xFFFFDAD9)
        ) else base.copy(
            secondary = Color(0xFF9C2636), onSecondary = Color.White,
            secondaryContainer = Color(0xFFFFE2E2), onSecondaryContainer = Color(0xFF681322),
            tertiary = Color(0xFF9C2636), onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFFE2E2), onTertiaryContainer = Color(0xFF681322)
        )
        Holiday.NEW_YEAR -> if (dark) base.copy(
            primary = Color(0xFFFFD777), onPrimary = Color(0xFF362600),
            primaryContainer = Color(0xFF49380E), onPrimaryContainer = Color(0xFFFFE5A5),
            secondary = Color(0xFFBDD1FF), onSecondary = Color(0xFF122B53),
            secondaryContainer = Color(0xFF243957), onSecondaryContainer = Color(0xFFDCE8FF),
            tertiary = Color(0xFFFFD777), onTertiary = Color(0xFF362600),
            tertiaryContainer = Color(0xFFFFD777), onTertiaryContainer = Color(0xFF362600),
            background = Color(0xFF0C1320), onBackground = Color(0xFFF0F3FA),
            surface = Color(0xFF121C2D), onSurface = Color(0xFFF0F3FA),
            surfaceVariant = Color(0xFF2A374C), onSurfaceVariant = Color(0xFFBDC9DE),
            surfaceContainerLowest = Color(0xFF080F1A), surfaceContainerLow = Color(0xFF121C2D),
            surfaceContainer = Color(0xFF172338), surfaceContainerHigh = Color(0xFF213049), surfaceContainerHighest = Color(0xFF2C3C55),
            outline = Color(0xFF8C9BB3), outlineVariant = Color(0xFF3B4A61), surfaceTint = Color(0xFFFFD777)
        ) else base.copy(
            primary = Color(0xFF705300), onPrimary = Color.White,
            primaryContainer = Color(0xFFFFE8A8), onPrimaryContainer = Color(0xFF433100),
            secondary = Color(0xFF304E7C), onSecondary = Color.White,
            secondaryContainer = Color(0xFFDCE8FF), onSecondaryContainer = Color(0xFF172E51),
            tertiary = Color(0xFF705300), onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFFDE88), onTertiaryContainer = Color(0xFF3B2A00),
            background = Color(0xFFF3F5FA), onBackground = Color(0xFF142139),
            surface = Color.White, onSurface = Color(0xFF142139),
            surfaceVariant = Color(0xFFE5EBF5), onSurfaceVariant = Color(0xFF4B5D78),
            surfaceContainerLow = Color(0xFFF7F9FF), surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFEBF0F9), surfaceContainerHighest = Color(0xFFE1E8F3),
            outline = Color(0xFF74849B), outlineVariant = Color(0xFFD1DAE9), surfaceTint = Color(0xFF705300)
        )
        null -> base
        else -> additionalSeasonalColors(base, dark, holiday)
    }
}

@Composable
internal fun TrackerTheme(appearance: AppearanceMode = AppearanceMode.AUTOMATIC, date: LocalDate = rememberLocalDate(), content: @Composable () -> Unit) {
    val holiday = Holiday.on(date)
    CompositionLocalProvider(LocalHoliday provides holiday) {
        MaterialExpressiveTheme(
            motionScheme = MotionScheme.expressive(),
            colorScheme = seasonalColors(appearance.isDark(isSystemInDarkTheme()), holiday),
            typography = TrackerTypography,
            shapes = Shapes(extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(28.dp)),
            content = content
        )
    }
}
