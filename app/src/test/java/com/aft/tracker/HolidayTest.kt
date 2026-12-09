package com.aft.tracker

import androidx.compose.ui.graphics.luminance
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class HolidayTest {
    @Test fun `themes apply only on the holiday date every year`() {
        for (year in listOf(2024, 2025, 2026, 2027, 2032)) {
            assertEquals(Holiday.CHRISTMAS, Holiday.on(LocalDate.of(year, 12, 25)))
            assertEquals(Holiday.NEW_YEAR, Holiday.on(LocalDate.of(year, 1, 1)))
            for (day in listOf(LocalDate.of(year, 12, 24), LocalDate.of(year, 12, 26), LocalDate.of(year, 12, 31), LocalDate.of(year, 1, 2), LocalDate.of(year, 6, 25))) {
                assertNull(Holiday.on(day))
            }
        }
    }

    @Test fun `holiday text and action colors remain readable in both appearances`() {
        for (dark in listOf(false, true)) for (holiday in Holiday.entries) {
            val c = seasonalColors(dark, holiday)
            val pairs = listOf(c.primary to c.onPrimary, c.primaryContainer to c.onPrimaryContainer,
                c.secondary to c.onSecondary, c.secondaryContainer to c.onSecondaryContainer,
                c.tertiary to c.onTertiary, c.tertiaryContainer to c.onTertiaryContainer,
                c.background to c.onBackground, c.surfaceContainer to c.onSurface,
                c.surfaceContainer to c.onSurfaceVariant, c.surfaceContainer to c.primary)
            pairs.forEach { (background, foreground) ->
                val a = background.luminance().toDouble()
                val b = foreground.luminance().toDouble()
                val ratio = (maxOf(a, b) + .05) / (minOf(a, b) + .05)
                assertTrue("$holiday dark=$dark contrast=$ratio", ratio >= 4.5)
            }
        }
    }
}
