package com.aft.tracker

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** App-specific seasonal colors; semantic M3 roles preserve the existing action hierarchy. */
private data class SeasonalPalette(
    val primary: Long, val primaryContainer: Long,
    val secondary: Long, val secondaryContainer: Long,
    val background: Long, val surface: Long, val ink: Long, val muted: Long
)

internal fun additionalSeasonalColors(base: ColorScheme, dark: Boolean, holiday: Holiday): ColorScheme {
    // Each row is primary/container, secondary/container, background/surface, text/muted text.
    val palette = when (holiday) {
        Holiday.HALLOWEEN -> if (dark) SeasonalPalette(
            0xFFFFB875, 0xFF573013, 0xFFD7B9FF, 0xFF49315E,
            0xFF151017, 0xFF211A25, 0xFFFFF1E8, 0xFFD3C1D9
        ) else SeasonalPalette(
            0xFF8B4100, 0xFFFFDFC1, 0xFF70428E, 0xFFEEDCFF,
            0xFFFFF7F0, 0xFFFFFBF7, 0xFF2D1B30, 0xFF69536D
        )
        Holiday.EASTER -> if (dark) SeasonalPalette(
            0xFFD8BDFF, 0xFF493365, 0xFFA4E7C6, 0xFF204B3C,
            0xFF15121C, 0xFF211D2C, 0xFFF7F0FF, 0xFFCDC2DB
        ) else SeasonalPalette(
            0xFF69408D, 0xFFEEDCFF, 0xFF22664C, 0xFFCCF4DF,
            0xFFFAF6FF, 0xFFFFFBFF, 0xFF271D33, 0xFF65576F
        )
        Holiday.ST_PATRICK -> if (dark) SeasonalPalette(
            0xFF87E5B2, 0xFF174C33, 0xFFF2D27D, 0xFF4C3D16,
            0xFF091710, 0xFF11251B, 0xFFEBFFF1, 0xFFB5D1BF
        ) else SeasonalPalette(
            0xFF17643E, 0xFFC5F4D7, 0xFF705600, 0xFFFFE9A6,
            0xFFF0F8EF, 0xFFFAFFF8, 0xFF142C1D, 0xFF4D6455
        )
        Holiday.INDEPENDENCE -> if (dark) SeasonalPalette(
            0xFFB6CEFF, 0xFF233F70, 0xFFFFB6B6, 0xFF5F2632,
            0xFF0D1425, 0xFF172138, 0xFFF5F3F0, 0xFFC4CCE0
        ) else SeasonalPalette(
            0xFF284F87, 0xFFDCE7FF, 0xFFA52C3D, 0xFFFFDDE0,
            0xFFF7F5F0, 0xFFFFFDF8, 0xFF17263E, 0xFF526079
        )
        Holiday.VETERANS -> if (dark) SeasonalPalette(
            0xFFDCC789, 0xFF4B4020, 0xFFC4D4A2, 0xFF36472A,
            0xFF14170E, 0xFF202619, 0xFFF7F6E6, 0xFFCACDB5
        ) else SeasonalPalette(
            0xFF69551F, 0xFFF1E1B1, 0xFF4C6336, 0xFFDEECC8,
            0xFFF7F7EC, 0xFFFFFEF5, 0xFF252B1B, 0xFF5F6550
        )
        Holiday.THANKSGIVING -> if (dark) SeasonalPalette(
            0xFFFFBD8A, 0xFF59371F, 0xFFE3CC8D, 0xFF494021,
            0xFF1B130E, 0xFF2B2018, 0xFFFFF2E3, 0xFFDCC6AF
        ) else SeasonalPalette(
            0xFF8A451A, 0xFFFFDFC4, 0xFF6A5923, 0xFFF1E5B7,
            0xFFFCF5E9, 0xFFFFFCF5, 0xFF342418, 0xFF715B48
        )
        else -> return base
    }
    val primary = Color(palette.primary)
    val primaryContainer = Color(palette.primaryContainer)
    val background = Color(palette.background)
    val surface = Color(palette.surface)
    val ink = Color(palette.ink)
    val muted = Color(palette.muted)
    val onAccent = if (dark) background else Color.White
    return base.copy(
        primary = primary, onPrimary = onAccent,
        primaryContainer = primaryContainer, onPrimaryContainer = ink,
        secondary = Color(palette.secondary), onSecondary = onAccent,
        secondaryContainer = Color(palette.secondaryContainer), onSecondaryContainer = ink,
        tertiary = Color(palette.secondary), onTertiary = onAccent,
        tertiaryContainer = Color(palette.secondaryContainer), onTertiaryContainer = ink,
        background = background, onBackground = ink,
        surface = surface, onSurface = ink, onSurfaceVariant = muted,
        surfaceVariant = lerp(surface, ink, .08f),
        surfaceContainerLowest = background, surfaceContainerLow = surface,
        surfaceContainer = surface, surfaceContainerHigh = lerp(surface, ink, .03f),
        surfaceContainerHighest = lerp(surface, ink, .06f),
        outline = lerp(surface, ink, .5f), outlineVariant = lerp(surface, ink, .18f),
        inverseSurface = ink, inverseOnSurface = background, inversePrimary = primaryContainer,
        surfaceTint = primary
    )
}
