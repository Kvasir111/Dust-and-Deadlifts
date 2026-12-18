package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.StudyCardsContent(personal: PersonalTools, busy: Boolean, change: (PersonalChange) -> Unit, openSource: (PdfStudyLink) -> Unit, reviewDue: Boolean = false, reviewHandled: () -> Unit = {}) {
    var deckId by rememberSaveable { mutableStateOf<String?>(null) }
    var review by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var addCard by rememberSaveable { mutableStateOf(false) }
    var editCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var editNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteDeckId by rememberSaveable { mutableStateOf<String?>(null) }
    var deckEditor by rememberSaveable { mutableStateOf(false) }
    var deckName by rememberSaveable { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }
    val selectedDeck = personal.decks.find { it.id == deckId }
    LaunchedEffect(personal.decks) { if (deckId != null && selectedDeck == null) deckId = null }
    LaunchedEffect(reviewDue) {
        if (reviewDue) {
            deckId = null
            review = true
            now = System.currentTimeMillis()
            reviewHandled()
        }
    }
    val due = personal.dueCards(now, selectedDeck?.id)
    val current = due.firstOrNull()
    var revealed by rememberSaveable(current?.id, current?.question, current?.answer, review) { mutableStateOf(false) }
    Text("Study cards", style = MaterialTheme.typography.headlineMedium)
    val cardCount = personal.cards.count { selectedDeck == null || it.deckId == selectedDeck.id }
    Text("$cardCount ${if (cardCount == 1) "card" else "cards"} · ${due.size} due for review", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!review, { review = false }, label = { Text("Browse") }, modifier = Modifier.testTag("study.browse"))
        FilterChip(review, { review = true; now = System.currentTimeMillis() }, label = { Text("Review due · ${due.size}") }, modifier = Modifier.testTag("study.review"))
    }
    var deckMenu by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            SecondaryButton(onClick = { deckMenu = true }, modifier = Modifier.testTag("study.decks")) { Text(selectedDeck?.name ?: "All decks") }
            DropdownMenu(deckMenu, { deckMenu = false }) {
                DropdownMenuItem(text = { Text("All decks") }, onClick = { deckId = null; deckMenu = false })
                personal.decks.forEach { deck -> DropdownMenuItem(text = { Text(deck.name) }, onClick = { deckId = deck.id; deckMenu = false }) }
            }
        }
        if (!review) {
            PrimaryButton(onClick = { addCard = true }, enabled = !busy && personal.cards.size < 1000, modifier = Modifier.testTag("study.add")) { Text("Add card") }
            var actions by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { actions = true }, enabled = !busy, modifier = Modifier.testTag("study.deck.actions")) { Text("Manage deck") }
                DropdownMenu(actions, { actions = false }) {
                    DropdownMenuItem(text = { Text(if (selectedDeck == null) "New deck" else "Rename deck") },
                        enabled = selectedDeck != null || personal.decks.size < 100, modifier = Modifier.testTag("study.deck.edit"),
                        onClick = { actions = false; deckName = selectedDeck?.name.orEmpty(); deckEditor = true })
                    if (selectedDeck != null) DropdownMenuItem(text = { Text("Delete deck") },
                        onClick = { actions = false; deleteDeckId = selectedDeck.id })
                }
            }
        }
    }
    if (review) {
        if (current == null) {
            Text("All caught up", style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("study.caughtUp"))
            val next = personal.cards.filter { selectedDeck == null || it.deckId == selectedDeck.id }.mapNotNull { it.progress?.dueAt }.minOrNull()
            Text(next?.let { "Next review: ${studyReviewDate(it)}" } ?: "Add a card to begin.")
        } else {
            Panel("${due.size} ${if (due.size == 1) "card" else "cards"} due", featured = true) {
                Text(current.question, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("study.question"))
                if (revealed) SelectionContainer { Text(current.answer, modifier = Modifier.testTag("study.answer")) }
                PrimaryButton(onClick = { revealed = !revealed }, modifier = Modifier.testTag("study.reveal")) { Text(if (revealed) "Hide answer" else "Reveal answer") }
                current.source?.let { source -> TextButton(onClick = { openSource(source) }, modifier = Modifier.testTag("study.source")) { Text(source.label) } }
                if (revealed) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecallGrade.entries.forEach { grade -> OutlinedButton(onClick = {
                        val expected = current; val time = System.currentTimeMillis()
                        change { it.rateCard(expected, grade, time) }; revealed = false; now = time
                    }, enabled = !busy, modifier = Modifier.testTag("study.grade.${grade.name}")) { Text(grade.label) } }
                }
            }
        }
        Details("Review intervals") { Text("Missed: 10 minutes. Hesitant: 1 day. Consecutive Nailed it ratings: 3, 7, 14, 30, 60, then 90 days. Editing a question or answer restarts that card. Reading answers in Browse does not change the schedule.") }
    } else {
        OutlinedTextField(query, { if (it.length <= 200) query = it }, label = { Text("Search cards") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("study.search"))
        val cards = personal.cards.filter { (selectedDeck == null || it.deckId == selectedDeck.id) && (it.question.contains(query, true) || it.answer.contains(query, true)) }
        if (cards.isEmpty()) Text(if (personal.cards.isEmpty()) "Create a deck and your first question, or add a card from a SOP page's More menu." else "No cards match this deck and search.")
        var visibleCount by rememberSaveable(query, deckId) { mutableIntStateOf(25) }
        cards.take(visibleCount).forEach { card ->
            Panel(personal.decks.first { it.id == card.deckId }.name) {
                Text(card.question, style = MaterialTheme.typography.titleMedium)
                Details("Read answer", card.id + card.answer) { SelectionContainer { Text(card.answer) } }
                Text(card.progress?.let { "${it.reviews} reviews · next ${studyReviewDate(it.dueAt)}" } ?: "New · ready for review", style = MaterialTheme.typography.bodySmall)
                card.source?.let { source -> TextButton(onClick = { openSource(source) }, modifier = Modifier.testTag("study.card.source.${card.id}")) { Text(source.label) } }
                var actions by remember(card.id) { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { actions = true }, modifier = Modifier.testTag("study.card.actions.${card.id}")) { Text("Card actions") }
                    DropdownMenu(actions, { actions = false }) {
                        DropdownMenuItem(text = { Text("Edit card") }, modifier = Modifier.testTag("study.card.edit.${card.id}"), onClick = { actions = false; editCardId = card.id })
                        DropdownMenuItem(text = { Text("Delete card") }, modifier = Modifier.testTag("study.card.delete.${card.id}"), onClick = { actions = false; deleteCardId = card.id })
                    }
                }
            }
        }
        if (cards.size > visibleCount) TextButton(onClick = { visibleCount += 25 }) { Text("Show more cards (${cards.size - visibleCount} remaining)") }
        Details("SOP page notes · ${personal.pdfNotes.size}") {
            if (personal.pdfNotes.isEmpty()) Text("Add a note from More in either SOP reader.")
            personal.pdfNotes.forEach { note ->
                TextButton(onClick = { openSource(note.source) }, modifier = Modifier.testTag("study.note.source.${note.id}")) { Text(note.source.label) }
                SelectionContainer { Text(note.text) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { editNoteId = note.id }) { Text("Edit note") }
                    TextButton(onClick = { deleteNoteId = note.id }) { Text("Delete note") }
                }
            }
        }
    }
    if (addCard || editCardId != null) {
        val existing = personal.cards.find { it.id == editCardId }
        StudyCardEditor(personal, existing, existing?.source, selectedDeck?.id, busy, change) { addCard = false; editCardId = null }
    }
    editNoteId?.let { id -> personal.pdfNotes.find { it.id == id }?.let { note -> PdfNoteEditor(note.source, note, busy, change) { editNoteId = null } } }
    if (deckEditor) AlertDialog(onDismissRequest = { deckEditor = false }, title = { Text(if (selectedDeck == null) "New deck" else "Rename deck") },
        text = { OutlinedTextField(deckName, { if (it.length <= 80) deckName = it }, label = { Text("Deck name") }, modifier = Modifier.testTag("study.deck.name")) },
        confirmButton = { TextButton(onClick = {
            val deck = StudyDeck(selectedDeck?.id ?: UUID.randomUUID().toString(), deckName.trim())
            change { it.copy(decks = it.decks.filterNot { d -> d.id == deck.id } + deck) }; deckId = deck.id; deckEditor = false
        }, enabled = deckName.isNotBlank(), modifier = Modifier.testTag("study.deck.save")) { Text("Save deck") } }, dismissButton = { TextButton(onClick = { deckEditor = false }) { Text("Cancel") } })
    deleteCardId?.let { id -> StudyDeleteDialog("Delete this card?", "Its review history will also be removed.", { deleteCardId = null }) {
        change { it.copy(cards = it.cards.filterNot { c -> c.id == id }) }; deleteCardId = null
    } }
    deleteDeckId?.let { id -> StudyDeleteDialog("Delete this deck?", "All ${personal.cards.count { it.deckId == id }} cards in this deck and their review histories will be removed.", { deleteDeckId = null }) {
        change { it.deleteDeck(id) }; deleteDeckId = null; deckId = null
    } }
    deleteNoteId?.let { id -> StudyDeleteDialog("Delete this page note?", "The PDF and your cards are kept.", { deleteNoteId = null }) {
        change { it.copy(pdfNotes = it.pdfNotes.filterNot { n -> n.id == id }) }; deleteNoteId = null
    } }
}

@Composable
private fun StudyDeleteDialog(title: String, text: String, close: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = confirm, modifier = Modifier.testTag("study.delete.confirm")) { Text("Delete") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable
internal fun StudyCardEditor(personal: PersonalTools, existing: StudyCard?, source: PdfStudyLink?, initialDeck: String?, busy: Boolean, change: (PersonalChange) -> Unit, close: () -> Unit) {
    var question by rememberSaveable(existing?.id) { mutableStateOf(existing?.question.orEmpty()) }
    var answer by rememberSaveable(existing?.id) { mutableStateOf(existing?.answer.orEmpty()) }
    var deckId by rememberSaveable(existing?.id) { mutableStateOf(existing?.deckId ?: initialDeck ?: personal.decks.firstOrNull()?.id) }
    var newDeckName by rememberSaveable { mutableStateOf("My study deck") }
    var keepSource by rememberSaveable { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val dirty = question != existing?.question.orEmpty() || answer != existing?.answer.orEmpty()
    val requestClose = { if (dirty) discard = true else close() }
    ToolDialog(if (existing == null) "New study card" else "Edit study card", requestClose) {
        Box {
            SecondaryButton(onClick = { menu = true }, modifier = Modifier.testTag("study.card.deck")) { Text(personal.decks.find { it.id == deckId }?.name ?: "New deck") }
            DropdownMenu(menu, { menu = false }) {
                personal.decks.forEach { deck -> DropdownMenuItem(text = { Text(deck.name) }, onClick = { deckId = deck.id; menu = false }) }
                if (personal.decks.size < 100) DropdownMenuItem(text = { Text("New deck") }, onClick = { deckId = null; menu = false })
            }
        }
        if (deckId == null) OutlinedTextField(newDeckName, { if (it.length <= 80) newDeckName = it }, label = { Text("Deck name") }, modifier = Modifier.fillMaxWidth().testTag("study.card.deckName"))
        OutlinedTextField(question, { if (it.length <= 1000) question = it }, label = { Text("Question") }, minLines = 2, modifier = Modifier.fillMaxWidth().testTag("study.card.question"))
        OutlinedTextField(answer, { if (it.length <= 5000) answer = it }, label = { Text("Answer") }, minLines = 4, modifier = Modifier.fillMaxWidth().testTag("study.card.answer"))
        if (source != null) LabeledSwitch("Link source page", source.label, keepSource, { keepSource = it })
        if (existing?.progress != null) Text("Changing the question or answer restarts this card's review schedule.", style = MaterialTheme.typography.bodySmall)
        PrimaryButton(onClick = {
            val newDeck = if (deckId == null) StudyDeck(UUID.randomUUID().toString(), newDeckName.trim()) else null
            val card = StudyCard(existing?.id ?: UUID.randomUUID().toString(), newDeck?.id ?: deckId!!, question.trim(), answer.trim(), source.takeIf { keepSource })
            change { current -> current.copy(decks = current.decks + listOfNotNull(newDeck)).saveCard(card) }; close()
        }, enabled = !busy && question.isNotBlank() && answer.isNotBlank() && (deckId != null || newDeckName.isNotBlank()), modifier = Modifier.testTag("study.card.save")) { Text("Save card") }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Discard unsaved card changes?") },
        confirmButton = { TextButton(onClick = close) { Text("Discard") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
}

@Composable
internal fun PdfNoteEditor(source: PdfStudyLink, existing: PdfStudyNote?, busy: Boolean, change: (PersonalChange) -> Unit, close: () -> Unit) {
    var text by rememberSaveable(existing?.id) { mutableStateOf(existing?.text.orEmpty()) }
    var discard by remember { mutableStateOf(false) }
    ToolDialog(if (existing == null) "New page note" else "Edit page note", { if (text != existing?.text.orEmpty()) discard = true else close() }) {
        Text(source.label)
        OutlinedTextField(text, { if (it.length <= 5000) text = it }, label = { Text("Page note") }, minLines = 5, modifier = Modifier.fillMaxWidth().testTag("study.note.text"))
        PrimaryButton(onClick = {
            val note = PdfStudyNote(existing?.id ?: UUID.randomUUID().toString(), source, text.trim())
            change { it.copy(pdfNotes = it.pdfNotes.filterNot { n -> n.id == note.id } + note) }; close()
        }, enabled = text.isNotBlank() && !busy, modifier = Modifier.testTag("study.note.save")) { Text("Save note") }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Discard unsaved note changes?") },
        confirmButton = { TextButton(onClick = close) { Text("Discard") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
}

private fun studyReviewDate(time: Long) = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
