package com.aft.tracker

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Actual local calendar dates, rather than substituted federal observance weekdays. */
internal enum class Holiday(
    val title: String, val message: String, val dayLabel: String,
    val badgeId: String, val badgeTitle: String
) {
    CHRISTMAS("Merry Liftmas", "A little holiday cheer for one determined monke.", "December 25", "holiday_christmas", "Sleigh the Workout"),
    NEW_YEAR("Happy New Year", "Fresh year. Same strong monke. Every workout counts.", "January 1", "holiday_new_year", "First Rep of the Year"),
    HALLOWEEN("Graveyard Shift", "Spooky season. Strong monke. Put those bones to work.", "October 31", "holiday_halloween", "Graveyard Gains"),
    EASTER("Spring Loaded", "A fresh start and a little spring in your stride.", "Easter Sunday (Western calendar)", "holiday_easter", "Spring Loaded"),
    ST_PATRICK("Luck Is Earned", "No lucky shortcuts. Just one determined monke.", "March 17", "holiday_st_patrick", "Luck Is Earned"),
    INDEPENDENCE("Stars, Stripes & Sweat", "A little red, white and blue for the troop.", "July 4", "holiday_independence", "Stars, Stripes & Sweat"),
    VETERANS("Built to Serve", "Honoring those who served. Keep moving with purpose.", "November 11", "holiday_veterans", "Built to Serve"),
    THANKSGIVING("Grateful Gains", "Good company. Good food. One more reason to move.", "Thanksgiving (fourth Thursday in November)", "holiday_thanksgiving", "Grateful Gains");

    fun dateIn(year: Int): LocalDate = when (this) {
        CHRISTMAS -> LocalDate.of(year, 12, 25)
        NEW_YEAR -> LocalDate.of(year, 1, 1)
        HALLOWEEN -> LocalDate.of(year, 10, 31)
        EASTER -> easter(year)
        ST_PATRICK -> LocalDate.of(year, 3, 17)
        INDEPENDENCE -> LocalDate.of(year, 7, 4)
        VETERANS -> LocalDate.of(year, 11, 11)
        THANKSGIVING -> LocalDate.of(year, 11, 1).with(TemporalAdjusters.dayOfWeekInMonth(4, DayOfWeek.THURSDAY))
    }

    companion object {
        fun on(date: LocalDate): Holiday? = entries.firstOrNull { it.dateIn(date.year) == date }

        // Gregorian Easter, J.-M. Oudin algorithm published by the US Naval Observatory:
        // https://aa.usno.navy.mil/faq/easter (integer arithmetic).
        private fun easter(year: Int): LocalDate {
            val century = year / 100
            val cycle = year % 19
            val correction = (century - 17) / 25
            var moon = (century - century / 4 - (century - correction) / 3 + 19 * cycle + 15) % 30
            moon -= (moon / 28) * (1 - (moon / 28) * (29 / (moon + 1)) * ((21 - cycle) / 11))
            val weekday = (year + year / 4 + moon + 2 - century + century / 4) % 7
            val offset = moon - weekday
            val month = 3 + (offset + 40) / 44
            return LocalDate.of(year, month, offset + 28 - 31 * (month / 4))
        }
    }
}
