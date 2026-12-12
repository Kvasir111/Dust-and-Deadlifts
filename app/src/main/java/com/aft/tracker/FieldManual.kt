package com.aft.tracker

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

data class ManualCheckItem(val id: String, val text: String, val checked: Boolean = false)
data class ManualPreferences(
    val bookmarks: Set<String> = emptySet(),
    val notes: String = "",
    val checklists: Map<String, List<ManualCheckItem>> = defaultManualChecklists(),
    val wocs: WocsProgress = WocsProgress()
) {
    fun validate() {
        wocs.validate()
        require(notes.length <= 20000)
        require(bookmarks.size <= 200 && bookmarks.all { it.matches(Regex("[a-zA-Z0-9_.-]{1,100}")) })
        require(checklists.keys == manualChecklistTitles.keys)
        checklists.values.forEach { items ->
            require(items.size <= 60 && items.map { it.id }.distinct().size == items.size)
            require(items.all { it.id.matches(Regex("[a-zA-Z0-9_.-]{1,100}")) && it.text.isNotBlank() && it.text.length <= 200 })
        }
    }
}

val manualChecklistTitles = linkedMapOf("ruck" to "Ruck", "run" to "Timed run", "aft" to "AFT", "course" to "Course requirements")
fun defaultManualChecklists(): Map<String, List<ManualCheckItem>> = mapOf(
    "ruck" to listOf("Confirm route, distance and target", "Weigh and secure the required load", "Check boots, socks and pack fit", "Plan water and weather protection", "Charge phone and check location access"),
    "run" to listOf("Confirm distance and finish-time target", "Check route or track lap distance", "Prepare shoes and weather-appropriate kit", "Review warm-up and pace plan"),
    "aft" to listOf("Confirm reporting time, location and instructions", "Confirm the applicable scoring standard", "Prepare required clothing and equipment", "Review event execution and Preparation Drill"),
    "course" to listOf("Confirm current instructions with course staff", "Check required load and what counts toward it", "Confirm route, timing and event rules")
).mapValues { (key, values) -> values.mapIndexed { index, text -> ManualCheckItem("$key-$index", text) } }

object ManualCodec {
    fun encode(value: ManualPreferences): JSONObject {
        value.validate()
        return JSONObject().apply {
            put("bookmarks", JSONArray(value.bookmarks.sorted())); put("notes", value.notes)
            put("wocs", WocsProgressCodec.encode(value.wocs))
            put("checklists", JSONObject().apply {
                value.checklists.forEach { (key, items) -> put(key, JSONArray().apply {
                    items.forEach { item -> put(JSONObject().put("id", item.id).put("text", item.text).put("checked", item.checked)) }
                }) }
            })
        }
    }
    fun decode(json: JSONObject, requireWocs: Boolean = false): ManualPreferences {
        require(!requireWocs || json.has("wocs")) { "Incomplete WOCS backup" }
        val saved = json.getJSONArray("bookmarks")
        val bookmarks = List(saved.length()) { saved.getString(it) }
        require(bookmarks.distinct().size == bookmarks.size)
        val lists = json.getJSONObject("checklists")
        return ManualPreferences(bookmarks.toSet(), json.getString("notes"), lists.keys().asSequence().associateWith { key ->
            val values = lists.getJSONArray(key)
            List(values.length()) { index -> values.getJSONObject(index).let { ManualCheckItem(it.getString("id"), it.getString("text"), it.getBoolean("checked")) } }
        }, if (json.has("wocs")) WocsProgressCodec.decode(json.getJSONObject("wocs")) else WocsProgress()).also { it.validate() }
    }
}

data class PaceSplit(val distance: Double, val seconds: Long)
data class PaceResult(val meters: Double, val seconds: Double) {
    fun pace(unit: DistanceUnit): Double = seconds * unit.meters / meters
    fun splits(unit: DistanceUnit): List<PaceSplit> {
        val distance = meters / unit.meters
        val result = (1..kotlin.math.floor(distance).toInt()).map { PaceSplit(it.toDouble(), (seconds * it / distance).roundToLong()) }.toMutableList()
        if (result.isEmpty() || kotlin.math.abs(result.last().distance - distance) > 0.000001) result += PaceSplit(distance, seconds.roundToLong())
        return result
    }
}
fun calculatePace(distance: Double, unit: DistanceUnit, seconds: Double, fromPace: Boolean = false): PaceResult? {
    if (!distance.isFinite() || distance !in 0.1..100.0 || !seconds.isFinite() || seconds <= 0) return null
    val total = if (fromPace) seconds * distance else seconds
    if (total !in 1.0..604800.0) return null
    return PaceResult(distance * unit.meters, total)
}

internal data class ManualGuide(val id: String, val title: String, val category: String, val summary: String,
    val sections: List<Pair<String, String>>, val source: String, val url: String?, val official: Boolean = false, val action: String? = null, val reviewed: String = FieldManual.REVIEWED)

internal object FieldManual {
    const val REVIEWED = "2026-12-10"
    const val DRILLS = "https://armypubs.army.mil/epubs/DR_pubs/DR_a/ARN45013-ATP_7-22.02-001-WEB-4.pdf"
    private const val AFT = "https://www.army.mil/aft/"
    private const val H2F = "https://www.army.mil/article/295085"
    private const val RUCK = "https://www.hprc-online.org/physical-fitness/training-performance/load-carriage-strategies-improve-military-fitness"
    val preparation = listOf("Bend and Reach", "Rear Lunge", "High Jumper", "Rower", "Squat Bender", "Windmill", "Forward Lunge", "Prone Row", "Bent-Leg Body Twist", "Push-Up")
    val recovery = listOf("Overhead Arm Pull", "Rear Lunge", "Extend and Flex", "Thigh Stretch", "Single-Leg Over", "Groin Stretch", "Calf Stretch", "Hamstring Stretch")
    private fun ordered(items: List<String>) = items.mapIndexed { index, name -> "${index + 1}. $name" }.joinToString("\n")
    val guides = listOf(
        ManualGuide(WocsStudy.GUIDE_ID, "Warrant officer definition", "WOCS", "Read and memorize your class-provided WO definition.",
            WocsStudy.definition.mapIndexed { index, text -> "Sentence ${index + 1}" to text }, "Class-provided WOCS reference", null, action = "study"),
        ManualGuide("prep", "Army Preparation Drill", "Drills", "Warm-up reference · ATP 7-22.02, chapter 3.",
            listOf("Drill order" to ordered(preparation), "Execution" to "Use chapter 3 for starting positions, cadence, counts and modified movements. Follow the repetitions directed for your training phase and session."), "ATP 7-22.02 · chapter 3", DRILLS, true),
        ManualGuide("recovery", "Army Recovery Drill", "Drills", "Cooldown reference · ATP 7-22.02, chapter 16.",
            listOf("Drill order" to ordered(recovery), "Execution" to "Use chapter 16 for each position, change of side and hold. Modified drills are covered separately. This sequence is a reference, not an automatic workout prescription."), "ATP 7-22.02 · chapter 16", DRILLS, true),
    ) + PrtDrillReferences.guides + listOf(
        ManualGuide("mdl", "Deadlift playbook", "AFT", "Three-repetition maximum deadlift.", listOf("Equipment" to "Hex bar and weight plates.", "Execution & faults" to "Use the hex bar and prescribed setup. Complete three controlled repetitions; review the Army demonstration for valid lifts and faults."), "Army AFT · MDL demonstration", AFT, true, "practice"),
        ManualGuide("hrp", "Push-up playbook", "AFT", "Hand-release push-up with arm extension.", listOf("Equipment" to "A level exercise surface.", "Execution & faults" to "Review body alignment, ground contact and arm extension in the official demonstration. Incomplete movement can cost a repetition."), "Army AFT · HRP demonstration", AFT, true, "practice"),
        ManualGuide("sdc", "Sprint-drag-carry playbook", "AFT", "Review every leg before test day.", listOf("Equipment" to "Two 40 lb kettlebells, a 90 lb sled and a marked lane.", "Execution & faults" to "Learn the sprint, drag, lateral, carry and final sprint sequence. Review turnaround, lane and equipment rules in the Army demonstration."), "Army AFT · SDC demonstration", AFT, true, "practice"),
        ManualGuide("plank", "Plank playbook", "AFT", "Position and termination rules.", listOf("Equipment" to "A level exercise surface.", "Execution & faults" to "Review elbow placement, body alignment and authorized contact points. Follow the grader's instructions and official termination criteria."), "Army AFT · PLK demonstration", AFT, true, "practice"),
        ManualGuide("2mr", "Two-mile run playbook", "AFT", "Plan your effort over the full course.", listOf("Equipment" to "A measured two-mile course.", "Execution & faults" to "Confirm the course and required laps. Review authorized assistance and footwear rules at the official source."), "Army AFT · 2MR guidance", AFT, true, "practice"),
        ManualGuide("ruck", "Ruck science", "Rucking", "Pack setup, load and preparation.", listOf("Pack fit" to "Keep heavy items close to your body and secure loose contents. Load placement depends on terrain; review HPRC's stable- and unstable-terrain examples. Use the frame and hip belt as intended.", "Build the foundation" to "Combine strength work with unloaded conditioning. Account for unit PT and occupational load; avoid trying to cram ruck preparation by abruptly increasing loaded mileage.", "Before stepping off" to "Check boot and sock fit during practice. Use the editable checklist for your route, required load, weather and communications."), "HPRC · load carriage guidance", RUCK, false, "ruck"),
        ManualGuide("recovery_basics", "Recovery den", "Readiness", "Sleep, nutrition and recovery resources.", listOf("Sleep" to "Plan time for sleep alongside training. Record practical observations in your field notes rather than treating one difficult day as a fitness verdict.", "Nutrition & recovery" to "Use H2F resources and your unit's performance team for fueling and recovery guidance matched to your workload. Course requirements and individual medical profiles still apply."), "Army H2F · official doctrine resources", H2F),
        ManualGuide("basics", "Training basics", "Training", "Understand the terms in your program.", listOf("Progressive overload" to "Gradually increase a training demand as you adapt: load, repetitions, distance or time. Track what changed so you can compare similar sessions.", "Easy work & intervals" to "Easy running supports repeatable aerobic training. Intervals alternate defined efforts with recovery; use the intensities and recovery periods in your chosen plan.", "Deloads & combined training" to "A deload temporarily reduces training demand. Count lifting, runs, rucks and unit PT together when planning hard days and recovery."), "Further reading · Army H2F doctrine", H2F)
    )
    fun matching(query: String, bookmarks: Set<String>, savedOnly: Boolean) = guides.filter {
        (!savedOnly || "guide.${it.id}" in bookmarks) && (query.isBlank() || listOf(it.title, it.category, it.summary, it.sections.joinToString { s -> s.first + " " + s.second }).any { text -> text.contains(query.trim(), true) })
    }
}
