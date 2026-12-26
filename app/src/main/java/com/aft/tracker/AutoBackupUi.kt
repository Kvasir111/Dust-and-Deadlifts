package com.aft.tracker

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@Composable
internal fun AutoBackupPanel(busy: Boolean) {
    val context = LocalContext.current
    val backups = remember { AutoBackup.get(context) }
    val state by backups.state.collectAsStateWithLifecycle()
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { backups.enable(BackupTarget.FILE, it) } }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { backups.enable(BackupTarget.FOLDER, it) } }
    Panel("AUTOMATIC BACKUP") {
        if (state.enabled) {
            Text(if (state.running) "Backing up…" else if (state.error != null) "Needs attention" else "On · about once a day when something changed", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("autobackup.status"))
            Text(if (state.target == BackupTarget.FILE) "Replaces ${state.name}" else "Keeps the newest 7 copies in ${state.name}")
            if (state.lastSuccess > 0) Text("Last saved ${shownDateTime(state.lastSuccess)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text("Save a JSON backup about once a day, whenever something changed. Pick the place once.")
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.enabled) SecondaryButton(onClick = backups::now, enabled = !busy && !state.running, modifier = Modifier.fillMaxWidth()) { Text("Back up now") }
        if (!state.enabled || state.error != null) {
            SecondaryButton(onClick = { file.launch("dust-and-deadlifts-auto-backup.json") }, enabled = !busy && !state.running, modifier = Modifier.fillMaxWidth().testTag("autobackup.file")) { Text("Choose a file · Google Drive") }
            SecondaryButton(onClick = { folder.launch(null) }, enabled = !busy && !state.running, modifier = Modifier.fillMaxWidth().testTag("autobackup.folder")) { Text("Choose a folder · phone or synced") }
        }
        if (state.enabled) TextButton(onClick = backups::disable, enabled = !state.running) { Text("Turn off") }
        Details("Which cloud apps work?") {
            Text("Google Drive: choose a file, open the menu in the file picker and select Drive. The same file is replaced each time.")
            Text("Proton Drive: its app does not let other apps save on their own. Use Share backup and pick Proton Drive.")
            Text("Other apps work if they appear in the file or folder picker. Turning this off or uninstalling leaves saved copies where they are.")
        }
    }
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
