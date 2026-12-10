package com.aft.tracker

/** Long-form CSV: one metric per row, with invariant units for spreadsheets. */
object CsvExport {
    fun encode(data: AppData, table: ScoreTable): String = buildString {
        fun cell(value: Any?) = "\"" + (value?.toString() ?: "").let { text ->
            // Treat user-entered formulas as literal text when opened in a spreadsheet.
            (if (text.trimStart().firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text).replace("\"", "\"\"")
        } + "\""
        fun row(vararg values: Any?) { append(values.joinToString(",", transform = ::cell)); append("\r\n") }
        row("record_id", "category", "date", "event_type", "source", "metric", "value", "unit", "context", "notes")
        data.fitness.sortedBy { it.date }.forEach { r ->
            val scores = table.scores(r)
            val context = "${r.standard.label}; age ${r.age}; ${r.tableVersion}"
            row(r.id, "AFT", r.date, r.eventType.label, "Manual", "total", scores.sum(), "points", context, r.notes)
            Event.entries.forEachIndexed { i, e ->
                row(r.id, "AFT", r.date, r.eventType.label, "Manual", e.label, r.results[i], if (e.timed) "seconds" else e.unit, context, r.notes)
                row(r.id, "AFT", r.date, r.eventType.label, "Manual", "${e.label} score", scores[i], "points", context, r.notes)
            }
        }
        data.eventPractice.sortedBy { it.date }.forEach { r ->
            val context = "${r.standard.label}; age ${r.age}; ${r.tableVersion}; single-event practice"
            row(r.id, "AFT practice", r.date, "Practice", "Manual", r.event.label, r.result, if (r.event.timed) "seconds" else r.event.unit, context, r.notes)
            row(r.id, "AFT practice", r.date, "Practice", "Manual", "${r.event.label} score", table.points(r.event, r.result, r.age, r.standard), "points", context, r.notes)
        }
        data.body.sortedBy { it.date }.forEach { r ->
            fun measurement(name: String, value: Double?, unit: String) { if (value != null) row(r.id, "Body", r.date, r.eventType.label, "Manual", name, value, unit, "", r.notes) }
            measurement("height", r.heightInches, "in"); measurement("waist", r.waistInches, "in"); measurement("WHtR", r.ratio, "ratio")
            measurement("weight", r.weightPounds, "lb"); measurement("body fat", r.bodyFatPercent, "%")
        }
        data.rucks.sortedBy { it.session.startedAt }.forEach { record ->
            val s = record.session
            val category = if (s.kind == WorkoutKind.RUCK) "Ruck" else "4-mile run"
            val context = "${s.terrain}; ${if (s.interrupted) "interrupted" else if (s.kind == WorkoutKind.FOUR_MILE_RUN && !s.runComplete()) "incomplete" else "saved"}; target ${s.plan.timeGoalSeconds ?: ""} seconds"
            fun metric(name: String, value: Any?, unit: String) { if (value != null) row(s.id, category, trendDate(s.startedAt), s.eventType.label, s.source.label(), name, value, unit, context, s.notes) }
            metric("distance", s.distanceMeters, "m"); metric("elapsed", s.elapsedMillis / 1000.0, "seconds"); metric("load", s.loadPounds, "lb")
            metric("pace", ruckPaceSeconds(s.distanceMeters, s.elapsedMillis, DistanceUnit.MILES), "seconds/mi")
            var previous = 0L
            s.splits.forEachIndexed { i, split -> metric("split ${i + 1}", (split.elapsedMillis - previous) / 1000.0, "seconds/${s.plan.unit.label}"); previous = split.elapsedMillis }
        }
    }
}
