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
internal fun rememberBackupHealth(data: AppData): BackupHealth? {
    var health by remember { mutableStateOf<BackupHealth?>(null) }
    LaunchedEffect(data) {
        health = when {
            data.training.lastBackupAt == null -> BackupHealth.NEVER
            data.training.lastBackupFingerprint == null -> BackupHealth.UNKNOWN
            else -> withContext(Dispatchers.Default) { backupHealth(data, backupFingerprint(data)) }
        }
    }
    return health
}
@Composable
internal fun BackupHealthTitle(health: BackupHealth?) = Text(when (health) {
    BackupHealth.NEVER -> "No backup yet"
    BackupHealth.UNKNOWN -> "Backup date known · freshness unknown"
    BackupHealth.CURRENT -> "Backed up · nothing new to save"
    BackupHealth.CHANGED -> "Changes since your last backup"
    null -> "Checking backup…"
}, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("backup.health"))

/** Overview summary. Settings shows the full controls in [BackupPanel]. */
@Composable
internal fun BackupHealthPanel(data: AppData, export: () -> Unit) {
    val context = LocalContext.current
    val automatic by remember { AutoBackup.get(context) }.state.collectAsStateWithLifecycle()
    val health = rememberBackupHealth(data)
    Panel("BACKUP HEALTH") {
        BackupHealthTitle(health)
        automatic.error?.let { Text("Automatic backup: $it", color = MaterialTheme.colorScheme.error) }
        Details("Backup details") {
            BackupDates(data, health)
            BackupHealthHelp()
            SecondaryButton(onClick = export, modifier = Modifier.fillMaxWidth().testTag("backup.export")) { Text("Export JSON backup") }
        }
    }
}

@Composable
internal fun BackupDates(data: AppData, health: BackupHealth?) {
    data.training.lastBackupAt?.let { Text("Last backup: ${shownDateTime(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (health != BackupHealth.CURRENT && backupDue(data)) Text("Your weekly backup reminder is due.", style = MaterialTheme.typography.bodySmall)
}
@Composable
internal fun BackupHealthHelp() = Details("What this checks") {
    Text("Compares saved records, settings and study material with your last successful backup. It cannot verify that you still have the file. Older backups need a new copy to establish freshness. Personal SOP PDFs are stored separately.")
}
