package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun ImportPreviewDialog(current: AppData, preview: ImportPreview, busy: Boolean, damagedData: Boolean, cancel: () -> Unit, confirm: (ImportMode) -> Unit) {
    var mode by rememberSaveable(preview) { mutableStateOf(if (damagedData) ImportMode.REPLACE else ImportMode.MERGE) }
    val backup = preview.data
    val merged = remember(current, backup) { mergeRecords(current, backup) }
    AlertDialog(onDismissRequest = { if (!busy) cancel() }, title = { Text("Preview backup") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${backup.recordCount()} saved records")
            Text("${backup.personal.targets.size} targets · ${backup.personal.decks.size} study decks · ${backup.personal.cards.size} cards · ${backup.personal.pdfNotes.size} page notes", style = MaterialTheme.typography.bodyMedium)
            Text("${backup.fitness.size} AFTs · ${backup.eventPractice.size} event practices · ${backup.body.size} body entries · ${backup.rucks.size} workouts", style = MaterialTheme.typography.bodyMedium)
            Column(Modifier.selectableGroup()) {
                ImportMode.entries.forEach { choice ->
                    val enabled = !busy && (!damagedData || choice == ImportMode.REPLACE)
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = mode == choice, enabled = enabled, role = Role.RadioButton, onClick = { mode = choice }), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == choice, onClick = null, enabled = enabled)
                        Text(if (choice == ImportMode.MERGE) "Merge records" else "Replace everything", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            if (mode == ImportMode.MERGE) {
                Text("${merged.added} new · ${merged.duplicates} duplicates skipped · ${merged.conflicts} conflicts skipped")
                Text("Keeps your profile, settings, Field Manual notes, checklists, bookmarks, targets, study decks/cards, page notes and local edits. Adds saved fitness/workout history only.", style = MaterialTheme.typography.bodyMedium)
                Details("How duplicates are handled") { Text("Matches record IDs. Distinct entries are kept even with matching values. Conflicting edits are skipped; the existing local record wins.", style = MaterialTheme.typography.bodyMedium) }
                if (backup.activeRuck != null) Text("The backup's active workout will not be merged.")
            } else {
                Text("Replaces ${current.recordCount()} current records, profile, settings, targets and all Field Manual/study data with this backup.", color = MaterialTheme.colorScheme.error)
                if (backup.activeRuck != null) Text("The backup's active workout will be recovered as paused or interrupted.")
            }
            Text(if (damagedData) "The unreadable local file will be preserved before replacement." else "Your current data will be saved locally first. Recover it from Settings → Data & backups. This copy does not survive uninstalling.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = { confirm(mode) }, enabled = !busy && current.activeRuck == null) { Text(if (busy) "Importing…" else if (mode == ImportMode.MERGE) "Confirm merge" else "Confirm replacement") } },
        dismissButton = { TextButton(onClick = cancel, enabled = !busy) { Text("Cancel") } })
}
