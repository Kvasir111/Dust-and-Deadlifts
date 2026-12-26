package com.aft.tracker

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** One status and one main action: turn automatic backup on, fix it, or run it now. */
@Composable
internal fun BackupPanel(data: AppData, busy: Boolean, export: () -> Unit, report: (String) -> Unit) {
    val context = LocalContext.current
    val backups = remember { AutoBackup.get(context) }
    val state by backups.state.collectAsStateWithLifecycle()
    val health = rememberBackupHealth(data)
    var choosing by rememberSaveable { mutableStateOf(false) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { backups.enable(BackupTarget.FILE, it) } }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { backups.enable(BackupTarget.FOLDER, it) } }
    val ready = !busy && !state.running
    Panel("BACKUP", featured = true) {
        BackupHealthTitle(health)
        BackupDates(data, health)
        Text(when {
            state.running -> "Backing up…"
            state.target == BackupTarget.FILE -> "Automatic backup is on. About once a day, if something changed, it replaces ${state.name}."
            state.target == BackupTarget.FOLDER -> "Automatic backup is on. About once a day, if something changed, it adds a copy to ${state.name} and keeps the newest 7."
            else -> "Automatic backup is off. Turn it on to save a copy about once a day when something changed."
        }, modifier = Modifier.testTag("autobackup.status"))
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            !state.enabled -> PrimaryButton(onClick = { choosing = true }, enabled = ready, modifier = Modifier.fillMaxWidth().testTag("autobackup.choose")) { Text("Turn on automatic backup") }
            state.error != null -> {
                PrimaryButton(onClick = { choosing = true }, enabled = ready, modifier = Modifier.fillMaxWidth().testTag("autobackup.choose")) { Text("Choose location again") }
                TextButton(onClick = backups::now, enabled = ready) { Text("Try again") }
            }
            else -> {
                PrimaryButton(onClick = backups::now, enabled = ready, modifier = Modifier.fillMaxWidth().testTag("autobackup.now")) { Text("Back up now") }
                TextButton(onClick = { choosing = true }, enabled = ready, modifier = Modifier.testTag("autobackup.choose")) { Text("Change location") }
            }
        }
        Details("More backup options") {
            ShareBackupButton(data, ready, report)
            Text("Sends one copy to an app you pick, such as Proton Drive.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SecondaryButton(onClick = export, enabled = ready, modifier = Modifier.fillMaxWidth().testTag("backup.export")) { Text("Export JSON backup") }
            Text("Saves one copy where you choose.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.enabled) TextButton(onClick = backups::disable, enabled = ready) { Text("Turn off automatic backup") }
            BackupHealthHelp()
        }
    }
    if (choosing) AlertDialog(onDismissRequest = { choosing = false }, title = { Text("Where should backups go?") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(onClick = { choosing = false; file.launch("dust-and-deadlifts-auto-backup.json") }, modifier = Modifier.fillMaxWidth().testTag("autobackup.file")) { Text("One file") }
            Text("Replaced each time. For Google Drive, open the menu in the file picker and select Drive.", style = MaterialTheme.typography.bodySmall)
            SecondaryButton(onClick = { choosing = false; folder.launch(null) }, modifier = Modifier.fillMaxWidth().testTag("autobackup.folder")) { Text("A folder") }
            Text("Keeps the newest 7 copies on this phone or in a synced folder.", style = MaterialTheme.typography.bodySmall)
            Text("Proton Drive does not let other apps save on their own. Use Share backup under More backup options.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.enabled) Text("Copies already saved stay where they are.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }, confirmButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } })
}

@Composable
internal fun ShareBackupButton(data: AppData, enabled: Boolean, report: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SecondaryButton(onClick = { scope.launch {
        try { context.startActivity(BackupShare.intent(context, data)) }
        catch (error: kotlinx.coroutines.CancellationException) { throw error }
        catch (_: Exception) { report("Could not prepare a backup to share.") }
    } }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("backup.share")) { Text("Share backup") }
}
