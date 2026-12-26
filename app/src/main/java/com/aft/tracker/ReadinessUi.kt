package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadinessPanel(data: AppData, table: ScoreTable, busy: Boolean, save: (TrainingPreferences) -> Unit, requirements: () -> Unit) {
    val today = rememberLocalDate()
    val items = readiness(data, table, today)
    val met = items.count { it.status == ReadinessStatus.MET }
    var windowMenu by remember { mutableStateOf(false) }
    Panel("AM I READY?", featured = true) {
        Text("$met / 3 targets met", style = MaterialTheme.typography.titleLargeEmphasized)
        Text("${data.training.course.name} · ${data.training.readinessDays} days · ${if (data.training.readinessIncludePractice) "practice included" else "record only"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { met / 3f }, modifier = Modifier.fillMaxWidth())
        items.forEach { item ->
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.title, style = MaterialTheme.typography.bodyMedium)
                Text(item.status.label, style = MaterialTheme.typography.labelLarge, color = if (item.status == ReadinessStatus.MET) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Details("Readiness details") {
            items.forEach { item ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ReadinessRow(item)
            }
        }
        Details("Readiness options & rules") {
            Box {
                TextButton(onClick = { windowMenu = true }, enabled = !busy) { Text("Recent: ${data.training.readinessDays} days", modifier = Modifier.weight(1f, fill = false)); AppIcon(AppIcons.ArrowDropDown, null) }
                DropdownMenu(expanded = windowMenu, onDismissRequest = { windowMenu = false }) {
                    listOf(30, 60, 90, 180).forEach { days ->
                        DropdownMenuItem(text = { Text("$days days") }, onClick = { windowMenu = false; save(data.training.copy(readinessDays = days)) })
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !data.training.readinessIncludePractice, onClick = { save(data.training.copy(readinessIncludePractice = false)) }, enabled = !busy, label = { Text("Record events") })
                FilterChip(selected = data.training.readinessIncludePractice, onClick = { save(data.training.copy(readinessIncludePractice = true)) }, enabled = !busy, label = { Text("Include practice") })
            }
            data.training.goals.aftPoints?.let { Text("Personal AFT goal: $it points · separate from course targets", style = MaterialTheme.typography.bodySmall) }
            Text("Latest event dates, not personal bests. Results up to ${data.training.readinessDays} days old count. Unspecified session types are excluded; edit an entry to label it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Compared with your current course settings. This is a training check, not official qualification. Body measurements remain in their own overview section.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = requirements, enabled = !busy) { Text("Edit requirements & goals") }
        }
    }
}

@Composable
private fun ReadinessRow(item: ReadinessItem) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(item.title) { mutableStateOf(false) }
    Surface(onClick = { expanded = !expanded }, color = Color.Transparent, shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Details expanded" else "Details collapsed" }) {
        Column(Modifier.animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(if (item.status == ReadinessStatus.MET) AppIcons.CheckCircle else AppIcons.Info, null,
                    tint = if (item.status == ReadinessStatus.MET) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(item.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                AppIcon(if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore, null)
            }
            Text(item.status.label, fontWeight = FontWeight.SemiBold, color = if (item.status == ReadinessStatus.MET) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            if (item.date != null) {
                Text(item.result, fontWeight = FontWeight.SemiBold)
            }
            if (expanded) {
                item.date?.let { Text(shownDate(it.toString()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("Target: ${item.target}", style = MaterialTheme.typography.bodyMedium)
                if (item.source.isNotBlank()) Text(item.source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            (if (expanded) item.feedback else emptyList()).forEach {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
