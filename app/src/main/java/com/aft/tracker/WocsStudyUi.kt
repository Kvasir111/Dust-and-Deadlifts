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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.WocsStudyContent(saved: Boolean, busy: Boolean, bookmark: () -> Unit) {
    var practice by rememberSaveable { mutableStateOf(false) }
    var sops by rememberSaveable { mutableStateOf(false) }
    var sentence by rememberSaveable { mutableIntStateOf(0) }
    var revealed by rememberSaveable(sentence) { mutableStateOf(false) }
    var hint by rememberSaveable(sentence) { mutableStateOf(false) }

    Text(if (sops) "WOCS SOPs" else "WO definition", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
    Text("WOCS · class-provided reference", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!practice && !sops, { practice = false; sops = false }, label = { Text("Read definition") }, modifier = Modifier.testTag("wocs.read"))
        FilterChip(practice && !sops, { practice = true; sops = false }, label = { Text("Practice recall") }, modifier = Modifier.testTag("wocs.practice"))
        FilterChip(sops, { sops = true }, label = { Text("SOP references") }, modifier = Modifier.testTag("wocs.sops"))
    }
    if (sops) {
        WocsSopShelf()
        return
    }
    TextButton(onClick = bookmark, enabled = !busy, modifier = Modifier.testTag("wocs.bookmark")) {
        Text(if (saved) "Remove bookmark" else "Bookmark definition")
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
        Text("Sentence ${sentence + 1} of ${WocsStudy.definition.size}", style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag("wocs.progress").semantics { liveRegion = LiveRegionMode.Polite })
        Panel(WocsStudy.cues[sentence], featured = true) {
            Column(Modifier.testTag("wocs.card").semantics { stateDescription = if (revealed) "Answer shown" else "Answer hidden" }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (revealed) {
                    Text(WocsStudy.definition[sentence], style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("wocs.answer"))
                } else {
                    Text("Say this sentence from memory, then reveal it to compare.")
                    if (hint) Text(WocsStudy.definition[sentence].split(' ').take(4).joinToString(" ") + "…", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("wocs.hint"))
                }
            }
            PrimaryButton(onClick = { revealed = !revealed }, modifier = Modifier.testTag("wocs.reveal")) { Text(if (revealed) "Hide sentence" else "Reveal sentence") }
            if (!revealed && !hint) TextButton(onClick = { hint = true }) { Text("Show opening words") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(onClick = { sentence-- }, enabled = sentence > 0, modifier = Modifier.testTag("wocs.previous")) { Text("Previous") }
            SecondaryButton(onClick = { sentence++ }, enabled = sentence < WocsStudy.definition.lastIndex, modifier = Modifier.testTag("wocs.next")) { Text("Next") }
        }
        TextButton(onClick = { sentence = 0; revealed = false; hint = false }) { Text("Start over") }
        Text("Cues are memory aids. The revealed sentences keep the exact class wording.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
