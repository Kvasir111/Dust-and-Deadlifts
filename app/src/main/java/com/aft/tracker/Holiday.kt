package com.aft.tracker

import java.time.LocalDate

internal enum class Holiday(val title: String, val message: String) {
    CHRISTMAS("Merry Liftmas", "A little holiday cheer for one determined monke."),
    NEW_YEAR("Happy New Year", "Fresh year. Same strong monke. Every workout counts.");

    companion object {
        fun on(date: LocalDate): Holiday? = when {
            date.monthValue == 12 && date.dayOfMonth == 25 -> CHRISTMAS
            date.monthValue == 1 && date.dayOfMonth == 1 -> NEW_YEAR
            else -> null
        }
    }
}
