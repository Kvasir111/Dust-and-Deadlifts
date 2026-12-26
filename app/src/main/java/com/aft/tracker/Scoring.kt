package com.aft.tracker

import java.io.Reader
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.UUID

enum class Event(val label: String, val unit: String, val lowerIsBetter: Boolean = false) {
    MDL("3-repetition deadlift", "lb"),
    HRP("Hand-release push-ups", "reps"),
    SDC("Sprint-drag-carry", "m:ss", true),
    PLK("Plank", "m:ss"),
    RUN("2-mile run", "m:ss", true);
    val timed get() = this == SDC || this == PLK || this == RUN
}

enum class Standard(val label: String) {
    GENERAL_MALE("General · male"), GENERAL_FEMALE("General · female"), COMBAT("Combat · sex-neutral");
    val requiredTotal get() = if (this == COMBAT) 350 else 300
}

enum class AppearanceMode(val label: String, val description: String) {
    AUTOMATIC("Automatic", "Follow your device setting"),
    LIGHT("Light", "Always use light colors"),
    DARK("Dark", "Always use dark colors");

    fun isDark(systemIsDark: Boolean): Boolean = when (this) {
        AUTOMATIC -> systemIsDark
        LIGHT -> false
        DARK -> true
    }
}

data class Profile(val age: Int = 25, val standard: Standard = Standard.GENERAL_MALE, val metric: Boolean = false, val appearance: AppearanceMode = AppearanceMode.AUTOMATIC,
    val dateStyle: DateStyle = DateStyle.ISO)

data class FitnessRecord(
    val id: String = UUID.randomUUID().toString(),
    val date: String,
    val age: Int,
    val standard: Standard,
    val results: List<Int>,
    val notes: String = "",
    val tableVersion: String = ScoreTable.VERSION,
    val eventType: EventType = EventType.UNSPECIFIED
)

/** A single practice result never represents a completed or qualifying AFT. */
data class EventPractice(
    val id: String = UUID.randomUUID().toString(),
    val date: String,
    val age: Int,
    val standard: Standard,
    val event: Event,
    val result: Int,
    val notes: String = "",
    val tableVersion: String = ScoreTable.VERSION
)

data class BodyRecord(
    val id: String = UUID.randomUUID().toString(),
    val date: String,
    val heightInches: Double,
    val waistInches: Double,
    val weightPounds: Double? = null,
    val bodyFatPercent: Double? = null,
    val notes: String = "",
    val eventType: EventType = EventType.UNSPECIFIED
) {
    val ratio get() = waistInches / heightInches
    // Normalize far beyond measurement precision to remove repeating cm/in conversion noise.
    // In particular, 89.1 cm / 162 cm must remain exactly at the .55 boundary.
    val meetsThreshold get() = BigDecimal.valueOf(waistInches).divide(BigDecimal.valueOf(heightInches), 12, RoundingMode.HALF_UP) < BigDecimal("0.55")
    val ratioText get() = BigDecimal.valueOf(waistInches).divide(BigDecimal.valueOf(heightInches), 3, RoundingMode.HALF_UP).toPlainString()
}

data class AppData(val profile: Profile = Profile(), val fitness: List<FitnessRecord> = emptyList(), val body: List<BodyRecord> = emptyList(),
    val rucks: List<RuckRecord> = emptyList(), val activeRuck: RuckSession? = null, val training: TrainingPreferences = TrainingPreferences(), val achievementPreferences: AchievementPreferences = AchievementPreferences(), val eventPractice: List<EventPractice> = emptyList(), val manual: ManualPreferences = ManualPreferences(), val personal: PersonalTools = PersonalTools())

class ScoreTable(reader: Reader) {
    private val thresholds: Map<Event, List<Pair<Int, List<Int?>>>> = reader.buffered().useLines { lines ->
        lines.drop(1).filter { it.isNotBlank() }.map { line ->
            val cells = line.split(',')
            require(cells.size == 22) { "Invalid scoring table row" }
            Triple(Event.valueOf(cells[0]), cells[1].toInt(), cells.drop(2).map { it.toIntOrNull() })
        }.toList().groupBy { it.first }.mapValues { (_, rows) -> rows.map { it.second to it.third }.sortedByDescending { it.first } }
    }

    fun points(event: Event, result: Int, age: Int, standard: Standard): Int {
        require(age >= 17 && result >= 0)
        val column = ageBand(age) * 2 + if (standard == Standard.GENERAL_FEMALE) 1 else 0
        return thresholds.getValue(event).firstOrNull { (_, values) ->
            values[column]?.let { if (event.lowerIsBetter) result <= it else result >= it } ?: false
        }?.first ?: 0
    }

    /** Least demanding published result that earns at least the requested score. Sparse rows stay sparse. */
    fun resultForPoints(event: Event, target: Int, age: Int, standard: Standard): Int? {
        require(target in 0..100 && age >= 17)
        val column = ageBand(age) * 2 + if (standard == Standard.GENERAL_FEMALE) 1 else 0
        val values = thresholds.getValue(event).filter { it.first >= target }.mapNotNull { it.second[column] }
        return if (event.lowerIsBetter) values.maxOrNull() else values.minOrNull()
    }

    fun scores(record: FitnessRecord): List<Int> {
        require(record.results.size == Event.entries.size)
        return Event.entries.mapIndexed { i, event -> points(event, record.results[i], record.age, record.standard) }
    }

    fun passes(record: FitnessRecord): Boolean = scores(record).let { scores -> scores.all { it >= 60 } && scores.sum() >= record.standard.requiredTotal }

    companion object {
        const val VERSION = "AFT 2025-06-01"
        fun ageBand(age: Int): Int {
            require(age >= 17)
            return if (age < 22) 0 else ((age - 22) / 5 + 1).coerceAtMost(9)
        }
    }
}

fun parseTime(value: String): Int? {
    if (!Regex("\\d{1,2}:[0-5]\\d").matches(value)) return null
    val parts = value.split(':').map(String::toInt)
    return (parts[0] * 60 + parts[1]).takeIf { it > 0 }
}

fun formatTime(seconds: Int): String = "%d:%02d".format(java.util.Locale.US, seconds / 60, seconds % 60)
fun validDate(text: String): Boolean = runCatching { LocalDate.parse(text).let { it.year >= 1900 && !it.isAfter(LocalDate.now()) } }.getOrDefault(false)
