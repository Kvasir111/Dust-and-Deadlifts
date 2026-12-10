package com.aft.tracker

enum class ImportMode { MERGE, REPLACE }
data class ImportPreview(val data: AppData)
data class MergeResult(val data: AppData, val added: Int, val duplicates: Int, val conflicts: Int)
data class RecordBatch(val fitness: List<FitnessRecord> = emptyList(), val body: List<BodyRecord> = emptyList(),
    val workouts: List<RuckRecord> = emptyList(), val practice: List<EventPractice> = emptyList(), val originalOrder: List<String> = emptyList())

fun validPracticeResult(event: Event, value: Int) = if (event.timed) value in 1..5999 else value in 0..1000
fun AppData.recordCount() = fitness.size + body.size + rucks.size + eventPractice.size
private fun AppData.recordIds() = (fitness.map { it.id } + body.map { it.id } + rucks.map { it.session.id } + eventPractice.map { it.id } + listOfNotNull(activeRuck?.id)).toSet()

/** Merge completed history only. Existing IDs, profile, preferences and active workout always win. */
fun mergeRecords(current: AppData, backup: AppData): MergeResult {
    val ids = current.recordIds().toMutableSet()
    var added = 0; var duplicates = 0; var conflicts = 0
    fun <T> merge(existing: List<T>, incoming: List<T>, id: (T) -> String, content: (T) -> Any): List<T> {
        val result = existing.toMutableList()
        val byId = existing.associateBy(id).toMutableMap()
        incoming.forEach { record ->
            val key = id(record); val value = content(record)
            when {
                key in ids -> if (byId[key]?.let(content) == value) duplicates++ else conflicts++
                else -> { result += record; ids += key; byId[key] = record; added++ }
            }
        }
        return result
    }
    val fitness = merge(current.fitness, backup.fitness, { it.id }, { it.copy(id = "") })
    val body = merge(current.body, backup.body, { it.id }, { it.copy(id = "") })
    val workouts = merge(current.rucks, backup.rucks, { it.session.id }, { it.copy(session = it.session.copy(id = "")) })
    val practice = merge(current.eventPractice, backup.eventPractice, { it.id }, { it.copy(id = "") })
    return MergeResult(current.copy(fitness = fitness, body = body, rucks = workouts, eventPractice = practice), added, duplicates, conflicts)
}

fun removedRecords(before: AppData, after: AppData) = RecordBatch(
    before.fitness.filter { r -> after.fitness.none { it.id == r.id } },
    before.body.filter { r -> after.body.none { it.id == r.id } },
    before.rucks.filter { r -> after.rucks.none { it.session.id == r.session.id } },
    before.eventPractice.filter { r -> after.eventPractice.none { it.id == r.id } },
    before.fitness.map { it.id } + before.body.map { it.id } + before.rucks.map { it.session.id } + before.eventPractice.map { it.id }
)

/** Undo only the removed records; never roll back unrelated saves, settings or an active workout. */
fun restoreDeleted(current: AppData, removed: RecordBatch): AppData {
    val ids = current.recordIds()
    val rank = removed.originalOrder.withIndex().associate { it.value to it.index }
    fun <T> restore(existing: List<T>, deleted: List<T>, id: (T) -> String): List<T> {
        val result = existing.toMutableList()
        deleted.filterNot { id(it) in ids }.forEach { record ->
            val original = rank[id(record)]
            if (original == null) result.add(record) else {
                // Anchor to surviving original neighbors; newly saved records remain later.
                val next = result.withIndex().filter { (rank[id(it.value)] ?: -1) > original }.minByOrNull { rank.getValue(id(it.value)) }
                val previous = result.withIndex().filter { (rank[id(it.value)] ?: Int.MAX_VALUE) < original }.maxByOrNull { rank.getValue(id(it.value)) }
                result.add(next?.index ?: previous?.let { it.index + 1 } ?: 0, record)
            }
        }
        return result
    }
    return current.copy(fitness = restore(current.fitness, removed.fitness) { it.id },
        body = restore(current.body, removed.body) { it.id },
        rucks = restore(current.rucks, removed.workouts) { it.session.id },
        eventPractice = restore(current.eventPractice, removed.practice) { it.id })
}
