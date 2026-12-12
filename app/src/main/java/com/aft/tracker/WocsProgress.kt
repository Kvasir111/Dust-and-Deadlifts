package com.aft.tracker

import org.json.JSONArray
import org.json.JSONObject

enum class RecallGrade(val label: String) { MISSED("Missed"), HESITANT("Hesitant"), NAILED("Nailed it") }
data class RecallProgress(val reviews: Int, val confidentStreak: Int, val reviewedAt: Long, val dueAt: Long, val grade: RecallGrade)
data class SopBookmark(val page: Int, val label: String)
data class SopReading(val fingerprint: String, val page: Int = 0, val bookmarks: List<SopBookmark> = emptyList())
data class WocsProgress(val recall: Map<Int, RecallProgress> = emptyMap(), val documents: Map<String, SopReading> = emptyMap()) {
    fun validate() {
        require(recall.keys.all { it in WocsStudy.definition.indices })
        recall.values.forEach {
            require(it.reviews in 1..1_000_000 && it.confidentStreak in 0..it.reviews)
            require((it.grade == RecallGrade.NAILED) == (it.confidentStreak > 0))
            require(it.reviewedAt in 1..MAX_TIME && it.dueAt in (it.reviewedAt + 1)..MAX_TIME)
        }
        require(documents.keys.all { key -> WocsSop.entries.any { it.name == key } })
        documents.values.forEach { doc ->
            require(doc.fingerprint.matches(Regex("[a-f0-9]{64}")) && doc.page in 0..999)
            require(doc.bookmarks.size <= 100 && doc.bookmarks.map { it.page }.distinct().size == doc.bookmarks.size)
            require(doc.bookmarks.all { it.page in 0..999 && it.label.isNotBlank() && it.label.length <= 100 })
        }
    }

    fun due(now: Long): List<Int> = WocsStudy.definition.indices.filter { (recall[it]?.dueAt ?: 0L) <= now }
        .sortedWith(compareBy<Int> { recall[it]?.dueAt ?: 0L }.thenBy { it })

    /** Expected review count makes a double tap or queued stale rating a no-op. */
    fun rate(index: Int, grade: RecallGrade, now: Long, expectedReviews: Int): WocsProgress {
        require(index in WocsStudy.definition.indices && now in 1..(MAX_TIME - 90 * DAY))
        val previous = recall[index]
        if ((previous?.reviews ?: 0) != expectedReviews || (previous?.dueAt ?: 0L) > now) return this
        val streak = if (grade == RecallGrade.NAILED) (previous?.confidentStreak ?: 0) + 1 else 0
        val interval = when (grade) {
            RecallGrade.MISSED -> 10 * 60_000L
            RecallGrade.HESITANT -> DAY
            RecallGrade.NAILED -> listOf(3, 7, 14, 30, 60, 90)[(streak - 1).coerceAtMost(5)] * DAY
        }
        return copy(recall = recall + (index to RecallProgress((previous?.reviews ?: 0) + 1, streak, now, now + interval, grade))).also { it.validate() }
    }

    fun document(sop: WocsSop, fingerprint: String): SopReading = documents[sop.name]?.takeIf { it.fingerprint == fingerprint } ?: SopReading(fingerprint)
    fun page(sop: WocsSop, fingerprint: String, page: Int): WocsProgress =
        copy(documents = documents + (sop.name to document(sop, fingerprint).copy(page = page))).also { it.validate() }
    fun bookmark(sop: WocsSop, fingerprint: String, page: Int, label: String?): WocsProgress {
        val document = document(sop, fingerprint)
        val saved = document.bookmarks.filterNot { it.page == page } + (label?.let { listOf(SopBookmark(page, it.trim())) } ?: emptyList())
        return copy(documents = documents + (sop.name to document.copy(bookmarks = saved.sortedBy { it.page }))).also { it.validate() }
    }

    companion object {
        const val DAY = 86_400_000L
        const val MAX_TIME = 253402300799999L
    }
}

typealias WocsChange = (WocsProgress) -> WocsProgress

object WocsProgressCodec {
    fun encode(value: WocsProgress): JSONObject {
        value.validate()
        return JSONObject().apply {
            put("recall", JSONObject().apply { value.recall.forEach { (index, r) -> put(index.toString(), JSONObject()
                .put("reviews", r.reviews).put("confidentStreak", r.confidentStreak).put("reviewedAt", r.reviewedAt)
                .put("dueAt", r.dueAt).put("grade", r.grade.name)) } })
            put("documents", JSONObject().apply { value.documents.forEach { (key, d) -> put(key, JSONObject()
                .put("fingerprint", d.fingerprint).put("page", d.page).put("bookmarks", JSONArray().apply {
                    d.bookmarks.forEach { put(JSONObject().put("page", it.page).put("label", it.label)) }
                })) } })
        }
    }
    fun decode(json: JSONObject): WocsProgress {
        val recall = json.getJSONObject("recall")
        val documents = json.getJSONObject("documents")
        return WocsProgress(recall.keys().asSequence().associate { key ->
            val index = key.toInt()
            require(key == index.toString())
            index to recall.getJSONObject(key).let { RecallProgress(it.getInt("reviews"), it.getInt("confidentStreak"), it.getLong("reviewedAt"), it.getLong("dueAt"), RecallGrade.valueOf(it.getString("grade"))) }
        }, documents.keys().asSequence().associateWith { key -> documents.getJSONObject(key).let { d ->
            val bookmarks = d.getJSONArray("bookmarks")
            SopReading(d.getString("fingerprint"), d.getInt("page"), List(bookmarks.length()) { i -> bookmarks.getJSONObject(i).let { SopBookmark(it.getInt("page"), it.getString("label")) } })
        } }).also { it.validate() }
    }
}
