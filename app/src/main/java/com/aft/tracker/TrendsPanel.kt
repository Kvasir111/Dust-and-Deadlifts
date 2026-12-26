package com.aft.tracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrendsPanel(data: AppData, table: ScoreTable) {
    var category by rememberSaveable { mutableStateOf(TrendCategory.AFT) }
    var metricKey by rememberSaveable { mutableStateOf("total") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showValues by rememberSaveable { mutableStateOf(false) }
    var typeFilter by rememberSaveable { mutableStateOf<EventType?>(null) }
    var filterExpanded by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val metrics = trendMetrics(category, data.profile.metric)
    val metric = metrics.firstOrNull { it.key == metricKey } ?: metrics.first()
    val points = remember(data, category, metric.key, typeFilter) { trendPoints(data, table, category, metric.key, typeFilter) }
    val selected = points.indexOfFirst { it.id == selectedId }.takeIf { it >= 0 } ?: points.lastIndex
    Panel("PROGRESS OVER TIME", featured = true) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrendCategory.entries.forEach { choice ->
                FilterChip(selected = category == choice, onClick = {
                    category = choice; metricKey = trendMetrics(choice, data.profile.metric).first().key; selectedId = null; showValues = false
                }, label = { Text(choice.label) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer))
            }
        }
        Box {
            SecondaryButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Metric: ${metric.label}") }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                metrics.forEach { choice -> DropdownMenuItem(text = { Text(choice.label) }, onClick = { metricKey = choice.key; selectedId = null; expanded = false }) }
            }
        }
        Box {
            TextButton(onClick = { filterExpanded = true }) { Text("Sessions: ${typeFilter?.label ?: "All"}") }
            DropdownMenu(expanded = filterExpanded, onDismissRequest = { filterExpanded = false }) {
                (listOf<EventType?>(null) + EventType.entries).forEach { type -> DropdownMenuItem(text = { Text(type?.label ?: "All sessions") }, onClick = { typeFilter = type; selectedId = null; filterExpanded = false }) }
            }
        }
        if (points.isEmpty()) {
            Text("No saved values for ${metric.label.lowercase()} yet.", fontWeight = FontWeight.SemiBold)
            Text("Log a result in ${when (category) { TrendCategory.AFT, TrendCategory.PRACTICE -> "AFT"; TrendCategory.BODY -> "Body"; else -> "Track" }} to start this chart.")
        } else {
            val point = points[selected]
            Text("${metric.format(point.value)} ${metric.unit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 24.sp, lineHeight = 32.sp), fontFamily = FontFamily.Monospace)
            Text("${shownDate(point.timestamp)} · ${point.detail}", style = MaterialTheme.typography.bodyMedium)
            Text("Record ${selected + 1} of ${points.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (points.size == 1) Text("First record saved. Add another to see change over time.")
            TrendChart(points, metric, selected) { selectedId = points[it].id }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(onClick = { selectedId = points[selected - 1].id }, enabled = selected > 0) { Text("Previous record") }
                SecondaryButton(onClick = { selectedId = points[selected + 1].id }, enabled = selected < points.lastIndex) { Text("Next record") }
            }
            if (points.size > 1) {
                val difference = points.last().value - points.first().value
                Text("First → latest: ${if (difference > 0) "+" else if (difference < 0) "−" else ""}${metric.format(kotlin.math.abs(difference))} ${metric.unit}", style = MaterialTheme.typography.bodyMedium)
            }
            MilestoneSummary(points, category, metric)
            TextButton(onClick = { showValues = !showValues }) { Text(if (showValues) "Hide recorded values" else "Show all recorded values") }
            if (showValues) points.forEach { value ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("${shownDate(value.timestamp)} · ${metric.format(value.value)} ${metric.unit}", fontWeight = FontWeight.SemiBold)
                Text(value.detail, style = MaterialTheme.typography.bodySmall)
            }
        }
        Details("About this chart", category) {
            Text("Tap a point or use Previous / Next. Dates reflect elapsed time; the vertical scale adjusts to your values.", style = MaterialTheme.typography.bodySmall)
            when (category) {
                TrendCategory.AFT -> Text("Scores use each test’s saved age and standard. Choose an event result to compare raw performance.", style = MaterialTheme.typography.bodySmall)
                TrendCategory.PRACTICE -> Text("Single-event practice only. These results do not count as full AFTs or readiness evidence.", style = MaterialTheme.typography.bodySmall)
            TrendCategory.BODY -> Text("Optional weight and body fat values appear only when recorded.", style = MaterialTheme.typography.bodySmall)
                TrendCategory.RUCK -> Text("Routes and distances can vary. Compare pace alongside distance; practice time excludes pauses; record time is continuous.", style = MaterialTheme.typography.bodySmall)
                TrendCategory.RUN -> Text("Completed four-mile runs only. Short or interrupted runs stay in Track history.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** A linear date axis, with readable values also exposed through native buttons and text. */
@Composable
private fun TrendChart(points: List<TrendPoint>, metric: TrendMetric, selected: Int, select: (Int) -> Unit) {
    val bounds = remember(points) { trendBounds(points) }
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val first = points.first().timestamp
    val span = (points.last().timestamp - first).coerceAtLeast(1).toDouble()
    fun x(index: Int, width: Float): Float = if (points.last().timestamp == first) width / 2 else ((points[index].timestamp - first) / span).toFloat() * width
    fun y(index: Int, height: Float): Float = (1 - (points[index].value - bounds.minimum) / (bounds.maximum - bounds.minimum)).toFloat() * height
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${metric.label} · ${metric.unit}", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.height(180.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(metric.format(bounds.maximum), style = MaterialTheme.typography.labelSmall)
                Text(metric.format((bounds.minimum + bounds.maximum) / 2), style = MaterialTheme.typography.labelSmall)
                Text(metric.format(bounds.minimum), style = MaterialTheme.typography.labelSmall)
            }
            val range = "${shownDate(first)} to ${shownDate(points.last().timestamp)}"
            Canvas(Modifier.weight(1f).height(180.dp)
                .semantics { contentDescription = "${metric.label} chart, ${points.size} records, $range. Use Previous record and Next record to inspect values." }
                .pointerInput(points) {
                    detectTapGestures { tap ->
                        val pad = 8.dp.toPx()
                        val width = size.width - 2 * pad
                        val height = size.height - 2 * pad
                        val index = points.indices.minByOrNull { hypot((x(it, width) + pad - tap.x).toDouble(), (y(it, height) + pad - tap.y).toDouble()) }
                        index?.let(select)
                    }
                }) {
                val pad = 8.dp.toPx()
                val width = size.width - 2 * pad
                val height = size.height - 2 * pad
                repeat(3) { index ->
                    val yy = pad + height * index / 2
                    drawLine(grid, Offset(pad, yy), Offset(pad + width, yy), 1.dp.toPx())
                }
                val path = Path()
                points.indices.forEach { index ->
                    val xx = pad + x(index, width); val yy = pad + y(index, height)
                    if (index == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
                }
                if (points.size > 1) drawPath(path, line, style = Stroke(2.dp.toPx()))
                points.indices.forEach { index -> drawCircle(line, 3.dp.toPx(), Offset(pad + x(index, width), pad + y(index, height))) }
                val center = Offset(pad + x(selected, width), pad + y(selected, height))
                drawCircle(surface, 7.dp.toPx(), center)
                drawCircle(line, 6.dp.toPx(), center, style = Stroke(2.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(shownDate(first), style = MaterialTheme.typography.labelSmall)
            if (points.last().timestamp != first) Text(shownDate(points.last().timestamp), style = MaterialTheme.typography.labelSmall)
        }
    }
}
