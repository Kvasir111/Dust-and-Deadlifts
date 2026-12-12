package com.aft.tracker

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONObject

data class TargetDate(val name: String, val date: String, val id: String = java.util.UUID.randomUUID().toString()) {
    fun validate() { require(name.isNotBlank() && name.length <= 80); require(LocalDate.parse(date).year in 1900..9999) }
    fun daysRemaining(today: LocalDate = LocalDate.now()): Long = ChronoUnit.DAYS.between(today, LocalDate.parse(date))
}
data class PdfStudyLink(val sop: WocsSop, val fingerprint: String, val page: Int) {
    fun validate() { require(fingerprint.matches(Regex("[a-f0-9]{64}")) && page in 0..999) }
    val label get() = "${sop.title} · PDF page ${page + 1}"
}
data class StudyDeck(val id: String, val name: String)
data class StudyCard(val id: String, val deckId: String, val question: String, val answer: String,
    val source: PdfStudyLink? = null, val progress: RecallProgress? = null)
data class PdfStudyNote(val id: String, val source: PdfStudyLink, val text: String)
data class PersonalTools(val targets: List<TargetDate> = emptyList(), val eventGoal: Int = 80,
    val decks: List<StudyDeck> = emptyList(), val cards: List<StudyCard> = emptyList(), val pdfNotes: List<PdfStudyNote> = emptyList()) {
    fun validate() {
        require(targets.size <= 20); targets.forEach { it.validate() }; require(eventGoal in 60..100)
        require(decks.size <= 100 && cards.size <= 1000 && pdfNotes.size <= 500)
        val ids = targets.map { it.id } + decks.map { it.id } + cards.map { it.id } + pdfNotes.map { it.id }
        require(ids.distinct().size == ids.size && ids.all { it.matches(Regex("[a-zA-Z0-9_.-]{1,100}")) })
        require(decks.all { it.name.isNotBlank() && it.name.length <= 80 })
        cards.forEach { card ->
            require(decks.any { it.id == card.deckId })
            require(card.question.isNotBlank() && card.question.length <= 1000 && card.answer.isNotBlank() && card.answer.length <= 5000)
            card.source?.validate(); card.progress?.validateRecall()
        }
        pdfNotes.forEach { it.source.validate(); require(it.text.isNotBlank() && it.text.length <= 5000) }
    }
    fun dueCards(now: Long, deckId: String? = null) = cards.filter { (deckId == null || it.deckId == deckId) && (it.progress?.dueAt ?: 0) <= now }
        .sortedWith(compareBy<StudyCard> { it.progress?.dueAt ?: 0 }.thenBy { it.id })
    fun saveCard(card: StudyCard): PersonalTools {
        val old = cards.find { it.id == card.id }
        val progress = old?.progress?.takeIf { old.question == card.question && old.answer == card.answer }
        return copy(cards = cards.filterNot { it.id == card.id } + card.copy(progress = progress)).also { it.validate() }
    }
    fun rateCard(expected: StudyCard, grade: RecallGrade, now: Long): PersonalTools {
        val current = cards.find { it.id == expected.id } ?: return this
        if (current != expected || (current.progress?.dueAt ?: 0) > now) return this
        return copy(cards = cards.map { if (it.id == current.id) it.copy(progress = nextRecall(it.progress, grade, now)) else it }).also { it.validate() }
    }
    fun deleteDeck(id: String) = copy(decks = decks.filterNot { it.id == id }, cards = cards.filterNot { it.deckId == id })
}
typealias PersonalChange = (PersonalTools) -> PersonalTools

internal fun RecallProgress.validateRecall() {
    require(reviews in 1..1_000_000 && confidentStreak in 0..reviews)
    require((grade == RecallGrade.NAILED) == (confidentStreak > 0))
    require(reviewedAt in 1..WocsProgress.MAX_TIME && dueAt in (reviewedAt + 1)..WocsProgress.MAX_TIME)
}
internal fun nextRecall(previous: RecallProgress?, grade: RecallGrade, now: Long): RecallProgress {
    require(now in 1..(WocsProgress.MAX_TIME - 90 * WocsProgress.DAY))
    val streak = if (grade == RecallGrade.NAILED) (previous?.confidentStreak ?: 0) + 1 else 0
    val interval = when (grade) {
        RecallGrade.MISSED -> 10 * 60_000L
        RecallGrade.HESITANT -> WocsProgress.DAY
        RecallGrade.NAILED -> listOf(3, 7, 14, 30, 60, 90)[(streak - 1).coerceAtMost(5)] * WocsProgress.DAY
    }
    return RecallProgress((previous?.reviews ?: 0) + 1, streak, now, now + interval, grade).also { it.validateRecall() }
}

object PersonalToolsCodec {
    private fun link(value: PdfStudyLink) = JSONObject().put("sop", value.sop.name).put("fingerprint", value.fingerprint).put("page", value.page)
    private fun link(json: JSONObject) = PdfStudyLink(WocsSop.valueOf(json.getString("sop")), json.getString("fingerprint"), json.getInt("page"))
    fun encode(value: PersonalTools): JSONObject {
        value.validate()
        return JSONObject().apply {
            put("targets", JSONArray().apply { value.targets.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("date", it.date)) } })
            put("eventGoal", value.eventGoal)
            put("decks", JSONArray().apply { value.decks.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) } })
            put("cards", JSONArray().apply { value.cards.forEach { c -> put(JSONObject().put("id", c.id).put("deckId", c.deckId).put("question", c.question).put("answer", c.answer)
                .put("source", c.source?.let(::link) ?: JSONObject.NULL).put("progress", c.progress?.let { r -> JSONObject()
                    .put("reviews", r.reviews).put("confidentStreak", r.confidentStreak).put("reviewedAt", r.reviewedAt).put("dueAt", r.dueAt).put("grade", r.grade.name) } ?: JSONObject.NULL)) } })
            put("pdfNotes", JSONArray().apply { value.pdfNotes.forEach { put(JSONObject().put("id", it.id).put("source", link(it.source)).put("text", it.text)) } })
        }
    }
    fun decode(json: JSONObject): PersonalTools {
        fun <T> list(key: String, read: (JSONObject) -> T): List<T> = json.getJSONArray(key).let { a -> List(a.length()) { read(a.getJSONObject(it)) } }
        return PersonalTools(list("targets") { TargetDate(it.getString("name"), it.getString("date"), it.getString("id")) }, json.getInt("eventGoal"),
            list("decks") { StudyDeck(it.getString("id"), it.getString("name")) },
            list("cards") { c -> StudyCard(c.getString("id"), c.getString("deckId"), c.getString("question"), c.getString("answer"), if (c.isNull("source")) null else link(c.getJSONObject("source")),
                if (c.isNull("progress")) null else c.getJSONObject("progress").let { RecallProgress(it.getInt("reviews"), it.getInt("confidentStreak"), it.getLong("reviewedAt"), it.getLong("dueAt"), RecallGrade.valueOf(it.getString("grade"))) }) },
            list("pdfNotes") { PdfStudyNote(it.getString("id"), link(it.getJSONObject("source")), it.getString("text")) }).also { it.validate() }
    }
}
