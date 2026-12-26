package com.aft.tracker

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.min

/** Badge eligibility comes from saved history; preferences prevent repeated celebrations. */
data class AchievementPreferences(val celebrations: Boolean = true, val initialized: Boolean = false, val seenIds: Set<String> = emptySet(), val firstBackupAt: Long? = null)
enum class BadgeCategory(val label: String) { FOUNDATION("Getting started"), AFT("AFT"), RUN("4-mile run"), RUCK("Ruck"), CONSISTENCY("Consistency"), SEASONAL("Seasonal") }
data class BadgeDefinition(val id: String, val title: String, val description: String, val category: BadgeCategory)
data class BadgeProgress(val definition: BadgeDefinition, val fraction: Double, val progress: String, val earnedOn: LocalDate? = null, val evidence: String = "") {
    val earned get() = earnedOn != null
}

object AchievementEngine {
    private data class Proof(val date: LocalDate, val detail: String)
    private data class Aft(val record: FitnessRecord, val points: Int, val passes: Boolean) {
        val date: LocalDate get() = LocalDate.parse(record.date)
        fun proof() = Proof(date, "${record.eventType.label} · ${record.standard.label} · $points / 500")
    }
    private data class Workout(val record: RuckRecord) {
        val s get() = record.session
        val date: LocalDate get() = LocalDate.parse(trendDate(s.startedAt))
        fun proof() = Proof(date, "${s.eventType.label} · ${s.source.label()} · ${String.format(Locale.US, "%.2f", s.distanceMeters / DistanceUnit.MILES.meters)} mi · ${formatDuration(s.elapsedMillis / 1000)}")
    }

    fun evaluate(data: AppData, table: ScoreTable): List<BadgeProgress> {
        val aft = data.fitness.map { Aft(it, table.scores(it).sum(), table.passes(it)) }.sortedWith(compareBy<Aft> { it.date }.thenBy { it.record.id })
        val workouts = data.rucks.filter { !it.session.running && !it.session.interrupted && it.session.elapsedMillis > 0 && it.session.distanceMeters >= 20 }.map(::Workout).sortedWith(compareBy<Workout> { it.s.startedAt }.thenBy { it.s.id })
        val rucks = workouts.filter { it.s.kind == WorkoutKind.RUCK }
        val runs = workouts.filter { it.s.kind == WorkoutKind.FOUR_MILE_RUN && it.s.runComplete() && it.s.pauseCount == 0 }
        val bodies = data.body.sortedWith(compareBy<BodyRecord> { it.date }.thenBy { it.id })
        val firstRuck = rucks.firstOrNull { it.s.distanceMeters + 1e-6 >= DistanceUnit.MILES.meters }
        val trainingDates = (aft.map { it.date } + rucks.filter { it.s.distanceMeters + 1e-6 >= DistanceUnit.MILES.meters }.map { it.date } + runs.map { it.date }).distinct().sorted()
        val result = mutableListOf<BadgeProgress>()
        fun badge(id: String, title: String, description: String, category: BadgeCategory, fraction: Double, progress: String, proof: Proof? = null) {
            result += BadgeProgress(BadgeDefinition(id, title, description, category), if (proof != null) 1.0 else fraction.coerceIn(0.0, .99), progress, proof?.date, proof?.detail.orEmpty())
        }
        fun first(id: String, title: String, description: String, proof: Proof?) = badge(id, title, description, BadgeCategory.FOUNDATION, 0.0, if (proof == null) "Not earned yet" else "Milestone logged", proof)
        first("first_aft", "First Formation", "Save your first complete five-event AFT.", aft.firstOrNull()?.proof())
        first("first_ruck", "Boots on the Ground", "Save a ruck of at least one mile. Paused practice rucks count; interrupted sessions do not.", firstRuck?.proof())
        first("first_four", "Four on the Floor", "Save your first completed, uninterrupted four-mile run.", runs.firstOrNull()?.proof())
        first("first_measurement", "Data, Not Guesswork", "Save your first body measurement entry.", bodies.firstOrNull()?.let { Proof(LocalDate.parse(it.date), "${it.eventType.label} · body measurements") })
        val foundations = listOfNotNull(aft.firstOrNull()?.proof(), firstRuck?.proof(), runs.firstOrNull()?.proof(), bodies.firstOrNull()?.let { Proof(LocalDate.parse(it.date), "Body measurements") })
        badge("well_rounded", "Well Rounded", "Log an AFT, a one-mile-or-longer ruck, a completed four-mile run, and body measurements.", BadgeCategory.FOUNDATION,
            foundations.size / 4.0, "${foundations.size} / 4 activity types", foundations.maxByOrNull { it.date }?.takeIf { foundations.size == 4 }?.let { it.copy(detail = "All four areas represented in your history") })
        first("backup", "Future You Says Thanks", "Export a full JSON backup of your history.", (data.achievementPreferences.firstBackupAt ?: data.training.lastBackupAt)?.let { Proof(LocalDate.parse(trendDate(it)), "Successful JSON backup") })

        val passing = aft.filter { it.passes }
        badge("aft_pass", "Green Across the Board", "Pass an AFT using that test's saved scoring age and standard, including every event minimum.", BadgeCategory.AFT,
            if (passing.isEmpty()) 0.0 else 1.0, if (passing.isEmpty()) "A passing test is the goal" else "Passing AFT saved", passing.firstOrNull()?.proof())
        val combat = passing.firstOrNull { it.record.standard == Standard.COMBAT }
        badge("aft_combat", "Combat Ready", "Pass an AFT explicitly scored using the combat standard. A general-standard total alone does not count.", BadgeCategory.AFT, 0.0, if (combat == null) "Passing combat-standard test needed" else "Combat standard met", combat?.proof())
        listOf(Triple(400, "Four Hundred Club", "aft_400"), Triple(450, "High Voltage", "aft_450"), Triple(500, "Maxed Out", "aft_500")).forEach { (target, title, id) ->
            val proof = passing.firstOrNull { it.points >= target }?.proof()
            val best = passing.maxOfOrNull { it.points } ?: 0
            badge(id, title, "Score at least $target / 500 on a passing AFT.", BadgeCategory.AFT, best / target.toDouble(), "Best passing total: $best / $target", proof)
        }
        var aftGain = 0
        var aftGainProof: Proof? = null
        aft.forEach { current ->
            val previous = aft.filter { it.date < current.date && it.record.standard == current.record.standard && ScoreTable.ageBand(it.record.age) == ScoreTable.ageBand(current.record.age) && it.record.tableVersion == current.record.tableVersion }.minOfOrNull { it.points }
            val improvement = previous?.let { current.points - it } ?: 0
            aftGain = maxOf(aftGain, improvement)
            if (aftGainProof == null && improvement >= 20) aftGainProof = current.proof()
        }
        badge("aft_improve_20", "Built, Not Born", "Improve an AFT total by 20 points over an earlier date using the same scoring age band, standard and table version.", BadgeCategory.AFT, aftGain / 20.0, "$aftGain / 20 points of comparable improvement", aftGainProof)
        val passingDays = passing.distinctBy { it.date }
        badge("aft_repeat", "Ready on Repeat", "Save passing AFTs on three different dates.", BadgeCategory.AFT, passingDays.size / 3.0, "${passingDays.size.coerceAtMost(3)} / 3 passing dates", passingDays.getOrNull(2)?.proof())

        listOf(Triple(40, "Breaking Forty", "run_sub40"), Triple(36, "Nine-Minute Club", "run_sub36"), Triple(32, "Eight-Minute Club", "run_sub32")).forEach { (minutes, title, id) ->
            val limit = minutes * 60000L
            val best = runs.minOfOrNull { it.s.elapsedMillis }
            badge(id, title, "Complete four miles in strictly under $minutes:00 using a continuous clock.", BadgeCategory.RUN, best?.let { limit.toDouble() / it } ?: 0.0,
                best?.let { "Best: ${formatDuration(it / 1000)} · target under $minutes:00" } ?: "Complete a four-mile run to start", runs.firstOrNull { it.s.elapsedMillis < limit }?.proof())
        }
        var runGain = 0L
        var runGainProof: Proof? = null
        runs.forEach { current ->
            val slower = runs.filter { it.date < current.date }.maxOfOrNull { it.s.elapsedMillis }
            val improvement = slower?.minus(current.s.elapsedMillis) ?: 0L
            runGain = maxOf(runGain, improvement)
            if (runGainProof == null && improvement >= 60000) runGainProof = current.proof()
        }
        badge("run_improve_60", "Minute Hand", "Cut at least one minute from a completed four-mile time compared with a run on an earlier date.", BadgeCategory.RUN, runGain / 60000.0, "${formatDuration(runGain / 1000)} / 0:01:00 improvement", runGainProof)
        val runDates = runs.distinctBy { it.date }
        badge("run_five", "Four-Mile Regular", "Complete four-mile runs on five different dates.", BadgeCategory.RUN, runDates.size / 5.0, "${runDates.size.coerceAtMost(5)} / 5 completed run dates", runDates.getOrNull(4)?.proof())
        val personalRun = runs.firstOrNull { it.s.plan.timeGoalSeconds != null && it.s.elapsedMillis <= it.s.plan.timeGoalSeconds!! * 1000L }
        badge("run_goal", "Beat the Brief", "Complete four miles at or below the personal finish target saved with that run.", BadgeCategory.RUN, 0.0, if (personalRun == null) "Meet a saved personal run target" else "Personal finish target met", personalRun?.proof())

        val timedRucks = rucks.filter { it.s.pauseCount == 0 && (it.s.source == RunSource.MANUAL || it.s.eventType != EventType.UNSPECIFIED) }
        listOf(Triple(105, "Pack the Standard", "ruck_sub105"), Triple(100, "Steady Under Load", "ruck_sub100"), Triple(90, "Dust in the Rearview", "ruck_sub90")).forEach { (minutes, title, id) ->
            val requirement = CourseRequirements(ruckSeconds = minutes * 60)
            val proof = timedRucks.firstOrNull { it.s.meetsCourse(requirement) }?.proof()
            val eligible = timedRucks.filter { it.s.loadPounds != null }
            val closest = eligible.maxByOrNull { min(min(it.s.distanceMeters / requirement.ruckMeters, it.s.loadPounds!! / 48), minutes * 60000.0 / it.s.elapsedMillis) }
            val fraction = closest?.let { min(min(it.s.distanceMeters / requirement.ruckMeters, it.s.loadPounds!! / 48), minutes * 60000.0 / it.s.elapsedMillis) } ?: 0.0
            badge(id, title, "Ruck at least 6.2 miles carrying at least 48 lb in strictly under ${formatDuration(minutes * 60L)}. Full continuous time required.", BadgeCategory.RUCK, fraction,
                closest?.let { "Closest: ${String.format(Locale.US, "%.2f", it.s.distanceMeters / DistanceUnit.MILES.meters)} mi · ${String.format(Locale.US, "%.1f", it.s.loadPounds)} lb · ${formatDuration(it.s.elapsedMillis / 1000)}" } ?: "Log distance, actual load, and continuous time", proof)
        }
        val longest = rucks.maxOfOrNull { it.s.distanceMeters / DistanceUnit.MILES.meters } ?: 0.0
        badge("ruck_ten", "Long Haul", "Save one ruck of at least 10 miles. Paused practice distance counts; interrupted sessions do not.", BadgeCategory.RUCK, longest / 10, "Longest: ${String.format(Locale.US, "%.2f", longest)} / 10 mi", rucks.firstOrNull { it.s.distanceMeters + 1e-6 >= 10 * DistanceUnit.MILES.meters }?.proof())
        listOf(Triple(25, "Boot Leather", "ruck_total25"), Triple(100, "Mile Collector", "ruck_total100")).forEach { (target, title, id) ->
            var total = 0.0
            var proof: Proof? = null
            rucks.forEach { ruck -> total += ruck.s.distanceMeters / DistanceUnit.MILES.meters; if (proof == null && total + 1e-9 >= target) proof = ruck.proof().copy(detail = "$target cumulative ruck miles reached") }
            badge(id, title, "Accumulate $target saved ruck miles. Paused practice distance counts; interrupted sessions do not.", BadgeCategory.RUCK, total / target, "${String.format(Locale.US, "%.1f", total)} / $target mi", proof)
        }

        var rollingBest = 0
        var rollingProof: Proof? = null
        trainingDates.forEach { date ->
            val count = trainingDates.count { it <= date && it >= date.minusDays(13) }
            rollingBest = maxOf(rollingBest, count)
            if (rollingProof == null && count >= 3) rollingProof = Proof(date, "Three distinct training dates within 14 days")
        }
        badge("three_days", "Three Good Days", "Train on three different dates within any 14-day window. An AFT, one-mile ruck or completed four-mile run counts.", BadgeCategory.CONSISTENCY, rollingBest / 3.0, "${rollingBest.coerceAtMost(3)} / 3 dates in a 14-day window", rollingProof)
        badge("ten_days", "Showing Up", "Build a history of 10 distinct training dates: AFTs, one-mile rucks or completed four-mile runs.", BadgeCategory.CONSISTENCY, trainingDates.size / 10.0, "${trainingDates.size.coerceAtMost(10)} / 10 training dates", trainingDates.getOrNull(9)?.let { Proof(it, "10 distinct training dates reached") })
        val weeks = trainingDates.groupBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.toSortedMap()
        var previousWeek: LocalDate? = null
        var consecutive = 0
        var bestWeeks = 0
        var weekProof: Proof? = null
        weeks.forEach { (week, dates) ->
            consecutive = if (previousWeek?.plusWeeks(1) == week) consecutive + 1 else 1
            bestWeeks = maxOf(bestWeeks, consecutive)
            if (weekProof == null && consecutive >= 4) weekProof = Proof(dates.first(), "Training in four consecutive Monday–Sunday weeks")
            previousWeek = week
        }
        badge("four_weeks", "Dust & Discipline", "Train at least once in each of four consecutive Monday–Sunday weeks. Earned weeks stay part of your history.", BadgeCategory.CONSISTENCY, bestWeeks / 4.0, "${bestWeeks.coerceAtMost(4)} / 4 consecutive training weeks", weekProof)
        badge("twelve_weeks", "The Long Game", "Train in 12 different Monday–Sunday weeks. They do not need to be consecutive.", BadgeCategory.CONSISTENCY, weeks.size / 12.0, "${weeks.size.coerceAtMost(12)} / 12 training weeks", weeks.entries.elementAtOrNull(11)?.value?.first()?.let { Proof(it, "Training logged in 12 distinct weeks") })
        val measurementDays = bodies.map { LocalDate.parse(it.date) }.distinct().sorted()
        val spaced = mutableListOf<LocalDate>()
        measurementDays.forEach { day -> if (spaced.isEmpty() || ChronoUnit.DAYS.between(spaced.last(), day) >= 7) spaced += day }
        badge("measurement_trend", "Trend Setter", "Log body measurements on four dates spaced at least seven days apart.", BadgeCategory.CONSISTENCY, spaced.size / 4.0, "${spaced.size.coerceAtMost(4)} / 4 weekly measurement dates", spaced.getOrNull(3)?.let { Proof(it, "Four measurements spaced at least seven days apart") })
        // Event practice is participation evidence here, never a completed AFT or readiness result.
        val holidayDates = (trainingDates + data.eventPractice.map { LocalDate.parse(it.date) }).distinct().sorted()
        Holiday.entries.forEach { holiday ->
            val date = holidayDates.firstOrNull { Holiday.on(it) == holiday }
            badge(holiday.badgeId, holiday.badgeTitle,
                "Log an AFT, individual AFT event practice, a ruck of at least one mile, or a completed uninterrupted four-mile run on ${holiday.dayLabel} in any year. Workout start dates count; practice and manual entries are welcome.",
                BadgeCategory.SEASONAL, 0.0, if (date == null) "Train on ${holiday.dayLabel} to unlock" else "Holiday workout logged",
                date?.let { Proof(it, "${holiday.dayLabel} training saved in your history") })
        }
        return result
    }

    fun baseline(data: AppData, table: ScoreTable): AppData = if (data.achievementPreferences.initialized) data else data.copy(
        achievementPreferences = data.achievementPreferences.copy(initialized = true, firstBackupAt = data.achievementPreferences.firstBackupAt ?: data.training.lastBackupAt, seenIds = data.achievementPreferences.seenIds + evaluate(data, table).filter { it.earned }.map { it.definition.id }))

    fun unseen(data: AppData, badges: List<BadgeProgress>): List<BadgeProgress> = if (!data.achievementPreferences.initialized || !data.achievementPreferences.celebrations) emptyList()
        else badges.filter { it.earned && it.definition.id !in data.achievementPreferences.seenIds }
}
