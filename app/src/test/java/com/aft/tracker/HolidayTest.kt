package com.aft.tracker

import androidx.compose.ui.graphics.luminance
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class HolidayTest {
    @Test fun `themes apply only on the holiday date every year`() {
        for (year in listOf(2024, 2025, 2026, 2027, 2032)) {
            for (holiday in Holiday.entries) {
                val date = holiday.dateIn(year)
                assertEquals(holiday, Holiday.on(date))
                assertNull(Holiday.on(date.minusDays(1)))
                assertNull(Holiday.on(date.plusDays(1)))
            }
            assertNull(Holiday.on(LocalDate.of(year, 6, 25)))
        }
    }

    @Test fun `Easter follows the Western calendar including earliest and latest dates`() {
        mapOf(1818 to "1818-03-22", 1943 to "1943-04-25", 2024 to "2024-03-31",
            2025 to "2025-04-20", 2026 to "2026-04-05", 2027 to "2027-03-28",
            2028 to "2028-04-16", 2038 to "2038-04-25").forEach { (year, date) ->
            assertEquals(LocalDate.parse(date), Holiday.EASTER.dateIn(year))
        }
    }

    @Test fun `Thanksgiving moves each year and federal holidays use actual dates`() {
        mapOf(2024 to 28, 2025 to 27, 2026 to 26, 2027 to 25, 2028 to 23, 2029 to 22).forEach { (year, day) ->
            assertEquals(LocalDate.of(year, 11, day), Holiday.THANKSGIVING.dateIn(year))
        }
        assertNull(Holiday.on(LocalDate.of(2026, 7, 3))) // Federal observed weekday.
        assertEquals(Holiday.INDEPENDENCE, Holiday.on(LocalDate.of(2026, 7, 4)))
        assertNull(Holiday.on(LocalDate.of(2028, 11, 10)))
        assertEquals(Holiday.VETERANS, Holiday.on(LocalDate.of(2028, 11, 11)))
        assertEquals(Holiday.entries.size, Holiday.entries.map { it.badgeId }.toSet().size)
    }

    @Test fun `holiday text and action colors remain readable in both appearances`() {
        for (dark in listOf(false, true)) for (holiday in Holiday.entries) {
            val c = seasonalColors(dark, holiday)
            val pairs = listOf(c.primary to c.onPrimary, c.primaryContainer to c.onPrimaryContainer,
                c.secondary to c.onSecondary, c.secondaryContainer to c.onSecondaryContainer,
                c.tertiary to c.onTertiary, c.tertiaryContainer to c.onTertiaryContainer,
                c.background to c.onBackground, c.surfaceContainer to c.onSurface,
                c.surfaceContainer to c.onSurfaceVariant, c.surfaceContainer to c.primary,
                c.surfaceContainerHigh to c.onSurface, c.surfaceContainerHighest to c.onSurfaceVariant,
                c.inverseSurface to c.inverseOnSurface, c.inverseSurface to c.inversePrimary)
            pairs.forEach { (background, foreground) ->
                val a = background.luminance().toDouble()
                val b = foreground.luminance().toDouble()
                val ratio = (maxOf(a, b) + .05) / (minOf(a, b) + .05)
                assertTrue("$holiday dark=$dark contrast=$ratio", ratio >= 4.5)
            }
        }
    }
}
