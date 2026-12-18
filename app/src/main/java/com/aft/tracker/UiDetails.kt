package com.aft.tracker

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/** Keep supporting information reachable without competing with results and actions. */
@Composable
internal fun Details(label: String, stateKey: Any = label, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec())) {
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }) {
            Text(label, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            AppIcon(if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore, null)
        }
        if (expanded) Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Save the opening values alongside the editable values across Activity recreation. */
@Composable
internal fun ReportEntryChanges(values: List<String>, changed: (Boolean) -> Unit) {
    val baseline = rememberSaveable { values.toList() }
    SideEffect { changed(values != baseline) }
}
