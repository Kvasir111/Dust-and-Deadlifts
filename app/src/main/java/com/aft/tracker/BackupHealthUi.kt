package com.aft.tracker

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun BackupHealthPanel(data: AppData, export: () -> Unit, compact: Boolean = false) {
    val context = LocalContext.current
    val automatic by remember { AutoBackup.get(context) }.state.collectAsStateWithLifecycle()
    var health by remember { mutableStateOf<BackupHealth?>(null) }
    LaunchedEffect(data) {
        health = when {
            data.training.lastBackupAt == null -> BackupHealth.NEVER
            data.training.lastBackupFingerprint == null -> BackupHealth.UNKNOWN
            else -> withContext(Dispatchers.Default) { backupHealth(data, backupFingerprint(data)) }
        }
    }
    Panel("BACKUP HEALTH") {
        Text(when (health) {
            BackupHealth.NEVER -> "No JSON backup exported yet"
            BackupHealth.UNKNOWN -> "Backup date known · freshness unknown"
            BackupHealth.CURRENT -> "Matches your last exported backup"
            BackupHealth.CHANGED -> "Changes since your last backup"
            null -> "Checking backup freshness…"
        }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("backup.health"))
        automatic.error?.let { Text("Automatic backup: $it", color = MaterialTheme.colorScheme.error) }
        if (compact) Details("Backup details") {
            BackupDetails(data, health)
            SecondaryButton(onClick = export, modifier = Modifier.fillMaxWidth().testTag("backup.export")) { Text("Export JSON backup") }
        } else {
            BackupDetails(data, health)
            SecondaryButton(onClick = export, modifier = Modifier.fillMaxWidth().testTag("backup.export")) { Text("Export JSON backup") }
        }
    }
}


@Composable
private fun BackupDetails(data: AppData, health: BackupHealth?) {
    data.training.lastBackupAt?.let { Text("Last export: ${shownDate(it)}", style = MaterialTheme.typography.bodySmall) }
    if (health != BackupHealth.CURRENT && backupDue(data)) Text("Your weekly backup reminder is due.", style = MaterialTheme.typography.bodySmall)
    Details("What this checks") {
        Text("Compares saved records, settings and study material with your last successful JSON export. It cannot verify that you still have the file. Older backups need a new export to establish freshness. Personal SOP PDFs are stored separately.")
    }
}
