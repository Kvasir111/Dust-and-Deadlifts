package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun TrainingLibraryEntry(open: () -> Unit) {
    OutlinedCard(onClick = open, modifier = Modifier.fillMaxWidth().testTag("training.open")) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_training_book), null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Monke Field Manual", style = MaterialTheme.typography.titleMedium)
                Text("Strength, rucking, running and AFT prep", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TrainingPrograms(query: String, savedOnly: Boolean, preferences: ManualPreferences, busy: Boolean, bookmark: (String) -> Unit) {
    var focus by rememberSaveable { mutableStateOf<TrainingFocus?>(null) }
    var freeOnly by rememberSaveable { mutableStateOf(false) }
    var failedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val uri = LocalUriHandler.current
    val resources = TrainingResources.matching(focus, freeOnly).filter {
        (!savedOnly || "program.${it.id}" in preferences.bookmarks) &&
            (query.isBlank() || listOf(it.title, it.provider, it.summary, it.fit).any { text -> text.contains(query.trim(), true) })
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Choose a training block. Read the full plan at its original source.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = focus == null, onClick = { focus = null }, label = { Text("All resources") })
            TrainingFocus.entries.forEach { item ->
                FilterChip(selected = focus == item, onClick = { focus = item }, label = { Text(item.label) }, modifier = Modifier.testTag("training.focus.${item.name}"))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Free resources only", modifier = Modifier.weight(1f))
            Switch(checked = freeOnly, onCheckedChange = { freeOnly = it }, modifier = Modifier.semantics { contentDescription = "Free resources only" })
        }
        Text("${resources.size} ${if (resources.size == 1) "resource" else "resources"}", style = MaterialTheme.typography.labelLarge)
        if (resources.isEmpty()) Text("No programs match. Try another search or filter.")
        resources.forEach { resource ->
            key(resource.id) {
                Panel(resource.kind, featured = true) {
                    Text(resource.title, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { bookmark("program.${resource.id}") }, enabled = !busy) { Text(if ("program.${resource.id}" in preferences.bookmarks) "Remove bookmark" else "Bookmark program") }
                    Text(resource.provider, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(resource.access.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                    Text(resource.summary)
                    Details("Fit & source notes", resource.id) {
                        Text(resource.fit)
                        Text(resource.selection, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(java.net.URI(resource.url).host, style = MaterialTheme.typography.labelMedium)
                    }
                    SecondaryButton(onClick = {
                        failedUrl = if (runCatching { uri.openUri(resource.url) }.isFailure) resource.url else null
                    }, modifier = Modifier.fillMaxWidth().testTag("training.source.${resource.id}").semantics {
                        contentDescription = "Open ${resource.title} at its original source in your browser"
                    }) {
                        Icon(painterResource(R.drawable.ic_open_external), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open original source")
                    }
                }
            }
        }
        Details("How this library is selected") {
            Text("Army and military human-performance references sit alongside established training authors and specialist coaching providers. Guides and complete programs are labeled separately. Commercial programs are independent of the Army.")
            Text("Choose one coherent plan that fits your current training and unit PT. Use its starting requirements and recovery guidance. Check current AFT and course requirements separately from older ACFT routines.")
            Text("Links open in your browser; the app sends no fitness records. Some sites sell books, plans or subscriptions. No affiliate links. Source review: ${TrainingResources.REVIEWED}.", style = MaterialTheme.typography.bodySmall)
        }
    }
    failedUrl?.let { url ->
        AlertDialog(onDismissRequest = { failedUrl = null }, title = { Text("Could not open the source") },
            text = { androidx.compose.foundation.text.selection.SelectionContainer { Text("Open this address in a browser:\n$url") } },
            confirmButton = { TextButton(onClick = { failedUrl = null }) { Text("Close") } })
    }
}
