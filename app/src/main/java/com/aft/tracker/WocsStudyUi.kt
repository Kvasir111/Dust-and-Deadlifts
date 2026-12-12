package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.WocsStudyContent(saved: Boolean, busy: Boolean, progress: WocsProgress, update: (WocsChange) -> Unit, personal: PersonalTools, updatePersonal: (PersonalChange) -> Unit, bookmark: () -> Unit) {
    var practice by rememberSaveable { mutableStateOf(false) }
    var review by rememberSaveable { mutableStateOf(false) }
    var sops by rememberSaveable { mutableStateOf(false) }
    var sentence by rememberSaveable { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(60_000) } }
    val due = progress.due(now)
    val current = if (review) due.firstOrNull() ?: 0 else sentence
    var revealed by rememberSaveable(current, review) { mutableStateOf(false) }
    var hint by rememberSaveable(current, review) { mutableStateOf(false) }

    Text(if (sops) "WOCS SOPs" else "WO definition", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
    Text("WOCS · class-provided reference", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!practice && !sops && !review, { practice = false; sops = false; review = false }, label = { Text("Read definition") }, modifier = Modifier.testTag("wocs.read"))
        FilterChip(practice && !sops && !review, { practice = true; sops = false; review = false }, label = { Text("Practice recall") }, modifier = Modifier.testTag("wocs.practice"))
        FilterChip(review && !sops, { review = true; practice = true; sops = false; now = System.currentTimeMillis() }, label = { Text("Spaced recall") }, modifier = Modifier.testTag("wocs.spaced"))
        FilterChip(sops, { sops = true }, label = { Text("SOP references") }, modifier = Modifier.testTag("wocs.sops"))
    }
    if (sops) {
        WocsSopShelf(progress, update, personal, updatePersonal)
        return
    }
    TextButton(onClick = bookmark, enabled = !busy, modifier = Modifier.testTag("wocs.bookmark")) {
        Text(if (saved) "Remove bookmark" else "Bookmark definition")
    }

    if (review) {
        Text("${due.size} of 6 sentences due", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("wocs.due"))
        if (due.isEmpty()) {
            Panel("All caught up") {
                Text("Your next review: ${progress.recall.values.minOfOrNull { it.dueAt }?.let(::reviewDate) ?: "ready when you are"}", modifier = Modifier.testTag("wocs.nextReview"))
                Text("Use Practice recall any time without changing your schedule.")
            }
            return
        }
    }

    if (!practice) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.testTag("wocs.definition")) {
                WocsStudy.definition.forEachIndexed { index, paragraph ->
                    Text(paragraph, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("wocs.paragraph.$index"))
                }
            }
        }
        Text("Class-provided wording, preserved verbatim. Use Practice recall to work through all six sentences.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Text("Sentence ${current + 1} of ${WocsStudy.definition.size}", style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag("wocs.progress").semantics { liveRegion = LiveRegionMode.Polite })
        Panel(WocsStudy.cues[current], featured = true) {
            Column(Modifier.testTag("wocs.card").semantics { stateDescription = if (revealed) "Answer shown" else "Answer hidden" }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (revealed) {
                    Text(WocsStudy.definition[current], style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("wocs.answer"))
                } else {
                    Text("Say this sentence from memory, then reveal it to compare.")
                    if (hint) Text(WocsStudy.definition[current].split(' ').take(4).joinToString(" ") + "…", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("wocs.hint"))
                }
            }
            PrimaryButton(onClick = { revealed = !revealed }, modifier = Modifier.testTag("wocs.reveal")) { Text(if (revealed) "Hide sentence" else "Reveal sentence") }
            if (!revealed && !hint) TextButton(onClick = { hint = true }) { Text("Show opening words") }
        }
        if (review && revealed) {
            Text("How did you recall it?", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecallGrade.entries.forEach { grade ->
                    OutlinedButton(onClick = {
                        val index = current
                        val expected = progress.recall[index]?.reviews ?: 0
                        val time = System.currentTimeMillis()
                        update { it.rate(index, grade, time, expected) }
                    }, enabled = !busy, modifier = Modifier.testTag("wocs.grade.${grade.name}")) { Text(grade.label) }
                }
            }
        }
        if (!review) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(onClick = { sentence-- }, enabled = sentence > 0, modifier = Modifier.testTag("wocs.previous")) { Text("Previous") }
            SecondaryButton(onClick = { sentence++ }, enabled = sentence < WocsStudy.definition.lastIndex, modifier = Modifier.testTag("wocs.next")) { Text("Next") }
        }
        TextButton(onClick = { sentence = 0; revealed = false; hint = false }) { Text("Start over") }
        }
        Text("Cues are memory aids. The revealed sentences keep the exact class wording.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (review) Details("How reviews are scheduled") {
            Text("Missed: 10 minutes. Hesitant: 1 day. Nailed it: 3, 7, 14, 30, 60, then 90 days after consecutive confident reviews. Missed or hesitant resets that streak. This is a study aid, not a measure of course readiness.")
        }
    }
}

private fun reviewDate(time: Long): String = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
