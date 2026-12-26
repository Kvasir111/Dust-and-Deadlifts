package com.aft.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

private enum class ManualSection(val label: String) { GUIDES("Guides"), WOCS("WOCS"), PROGRAMS("Programs"), TOOLS("Pace tools"), CHECKLISTS("Checklists"), NOTES("Training notes"), STUDY("Study cards") }

private enum class ManualGroup(val label: String, val first: ManualSection) {
    REFERENCES("References", ManualSection.GUIDES), STUDY("Study", ManualSection.STUDY), TOOLS("Tools", ManualSection.TOOLS)
}

private val ManualSection.group: ManualGroup get() = when (this) {
    ManualSection.GUIDES, ManualSection.PROGRAMS -> ManualGroup.REFERENCES
    ManualSection.WOCS, ManualSection.STUDY -> ManualGroup.STUDY
    else -> ManualGroup.TOOLS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FieldManualScreen(data: AppData, busy: Boolean, save: (ManualPreferences) -> Unit,
    practice: (Event) -> Unit, track: (WorkoutKind, PaceResult?) -> Unit, updateWocs: (WocsChange) -> Unit, updatePersonal: (PersonalChange) -> Unit, initialGuide: String? = null, guideHandled: () -> Unit = {}, workoutActive: Boolean = false) {
    var section by rememberSaveable { mutableStateOf(ManualSection.GUIDES) }
    var reviewDue by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var guideId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(initialGuide) { if (initialGuide != null) { guideId = initialGuide; guideHandled() } }
    var sourceSop by rememberSaveable { mutableStateOf<WocsSop?>(null) }
    var sourceFingerprint by rememberSaveable { mutableStateOf("") }
    var sourcePage by rememberSaveable { mutableIntStateOf(0) }
    val openSource: (PdfStudyLink) -> Unit = { sourceSop = it.sop; sourceFingerprint = it.fingerprint; sourcePage = it.page }
    sourceSop?.let { sop -> LinkedSopReader(PdfStudyLink(sop, sourceFingerprint, sourcePage), preferences = data.manual.wocs, personal = data.personal, update = updateWocs, updatePersonal = updatePersonal) { sourceSop = null } }
    val sectionState = rememberSaveableStateHolder()
    val preferences = data.manual
    val bookmark: (String) -> Unit = { id -> save(preferences.copy(bookmarks = if (id in preferences.bookmarks) preferences.bookmarks - id else preferences.bookmarks + id)) }
    val guide = FieldManual.guides.find { it.id == guideId }
    BackHandler(guide != null) { guideId = null }
    Page(guideId ?: section.name) {
        if (guide != null) {
            TextButton(onClick = { guideId = null }) { AppIcon(AppIcons.ArrowBack, null); Text("Back to guides") }
            if (guide.action == "study") {
                WocsStudyContent("guide.${guide.id}" in preferences.bookmarks, busy, preferences.wocs, updateWocs, data.personal, updatePersonal) { bookmark("guide.${guide.id}") }
            } else {
            Text(guide.title, style = MaterialTheme.typography.headlineMedium)
            Text(if (guide.official) "Official reference summary" else "Training reference", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(guide.summary)
            TextButton(onClick = { bookmark("guide.${guide.id}") }, enabled = !busy, modifier = Modifier.testTag("manual.bookmark")) {
                Text(if ("guide.${guide.id}" in preferences.bookmarks) "Remove bookmark" else "Bookmark guide")
            }
            guide.sections.forEach { (title, text) -> Panel(title) { Text(text) } }
            Text("${guide.source} · reviewed ${guide.reviewed}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            guide.url?.let { ManualSource(it) }
            if (guide.action == "practice") SecondaryButton(onClick = {
                practice(when (guide.id) { "hrp" -> Event.HRP; "sdc" -> Event.SDC; "plank" -> Event.PLK; "2mr" -> Event.RUN; else -> Event.MDL })
            }, enabled = !busy) { Text("Log event practice") }
            if (guide.action == "ruck") SecondaryButton(onClick = { track(WorkoutKind.RUCK, null) }) { Text("Open ruck setup") }
            }
        } else {
            MonkeBanner(MonkeSection.LIBRARY, compact = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ManualGroup.entries.forEach { group ->
                    FilterChip(selected = section.group == group, onClick = { section = group.first }, label = { Text(group.label) }, modifier = Modifier.testTag("manual.group.${group.name}"))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ManualSection.entries.filter { it.group == section.group }.forEach { item ->
                    FilterChip(selected = section == item, onClick = { section = item }, label = { Text(item.label) }, modifier = Modifier.testTag("manual.section.${item.name}"))
                }
            }
            if (section.group == ManualGroup.REFERENCES) {
                val due = data.personal.dueCards(System.currentTimeMillis()).size
                if (due > 0) TextButton(onClick = { reviewDue = true; section = ManualSection.STUDY }, modifier = Modifier.testTag("manual.continueStudy")) { Text("Continue studying · $due due") }
            }
            sectionState.SaveableStateProvider(section.name) { when (section) {
                ManualSection.GUIDES, ManualSection.PROGRAMS -> {
                    OutlinedTextField(query, { if (it.length <= 200) query = it }, label = { Text("Search the manual") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("manual.search"))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(savedOnly, { savedOnly = it }, modifier = Modifier.testTag("manual.savedOnly").semantics { contentDescription = "Bookmarked only" })
                        Text("Bookmarked only")
                        if (query.isNotEmpty() || savedOnly) TextButton(onClick = { query = ""; savedOnly = false }) { Text("Clear filters") }
                    }
                    if (section == ManualSection.PROGRAMS) TrainingPrograms(query, savedOnly, preferences, busy, bookmark)
                    else {
                        Text("Quick references · available offline", style = MaterialTheme.typography.titleMedium)
                        val guides = FieldManual.matching(query, preferences.bookmarks, savedOnly)
                        if (guides.isEmpty()) Text("No guides match. Try another search or bookmark a guide.")
                        guides.forEach { item -> OutlinedCard(onClick = { guideId = item.id }, modifier = Modifier.fillMaxWidth().testTag("manual.guide.${item.id}")) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(item.category, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Text(item.title, style = MaterialTheme.typography.titleLarge)
                                Text(item.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if ("guide.${item.id}" in preferences.bookmarks) Text("Bookmarked", style = MaterialTheme.typography.labelMedium)
                            }
                        } }
                    }
                }
                ManualSection.TOOLS -> ManualPaceTools(data, workoutActive, track)
                ManualSection.CHECKLISTS -> ManualChecklists(preferences, busy, save)
                ManualSection.NOTES -> {
                    Text("General training notes. Notes linked to SOP pages are in Study cards.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ManualNotes(preferences, busy, save)
                }
                ManualSection.STUDY -> StudyCardsContent(data.personal, busy, updatePersonal, openSource, reviewDue) { reviewDue = false }
                ManualSection.WOCS -> WocsStudyContent("guide.${WocsStudy.GUIDE_ID}" in preferences.bookmarks, busy, preferences.wocs, updateWocs, data.personal, updatePersonal) { bookmark("guide.${WocsStudy.GUIDE_ID}") }
            } }
        }
    }
}

@Composable
private fun ManualSource(url: String) {
    val handler = LocalUriHandler.current
    var failed by rememberSaveable { mutableStateOf(false) }
    SecondaryButton(onClick = { failed = runCatching { handler.openUri(url) }.isFailure }) { Text("Open original source") }
    Text("Full instructions and demonstrations open online. The app sends no fitness records.", style = MaterialTheme.typography.bodySmall)
    if (failed) AlertDialog(onDismissRequest = { failed = false }, title = { Text("Could not open the source") },
        text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(url) } },
        confirmButton = { TextButton(onClick = { failed = false }) { Text("Close") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.ManualPaceTools(data: AppData, workoutActive: Boolean, track: (WorkoutKind, PaceResult?) -> Unit) {
    var unit by rememberSaveable { mutableStateOf(if (data.profile.metric) DistanceUnit.KILOMETERS else DistanceUnit.MILES) }
    var distance by rememberSaveable { mutableStateOf((FOUR_MILE_METERS / unit.meters).toString()) }
    var time by rememberSaveable { mutableStateOf(formatDuration(data.training.goals.runSeconds.toLong())) }
    var fromPace by rememberSaveable { mutableStateOf(false) }
    Text("Pace & split planner", style = MaterialTheme.typography.headlineSmall)
    Text("Plan a finish time or a pace. Presets use your saved goals and course requirements.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Four-mile goal", "Four-mile requirement", "Ruck goal", "Ruck requirement").forEachIndexed { index, label ->
            AssistChip(onClick = {
                val meters = if (index < 2) FOUR_MILE_METERS else data.training.course.ruckMeters
                distance = (meters / unit.meters).toString()
                time = formatDuration(when (index) { 0 -> data.training.goals.runSeconds; 1 -> data.training.course.runSeconds; 2 -> data.training.goals.ruckSeconds; else -> data.training.course.ruckSeconds }.toLong())
                fromPace = false
            }, label = { Text(label) })
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DistanceUnit.entries.forEach { choice -> FilterChip(selected = unit == choice, onClick = {
            distance.toDoubleOrNull()?.let { distance = (it * unit.meters / choice.meters).toString() }
            if (fromPace) parseManualTime(time)?.let { time = formatPace(it * choice.meters / unit.meters) }
            unit = choice
        }, label = { Text(choice.label) }) }
    }
    Input("Distance (${unit.label})", distance, { distance = it }, keyboard = KeyboardType.Decimal)
    val result = calculatePace(distance.toDoubleOrNull() ?: Double.NaN, unit, parseManualTime(time)?.toDouble() ?: Double.NaN, fromPace)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!fromPace, { if (fromPace) { result?.let { time = formatDuration(it.seconds.roundToLong()) }; fromPace = false } }, label = { Text("Finish time") })
        FilterChip(fromPace, { if (!fromPace) { result?.let { time = formatPace(it.pace(unit)) }; fromPace = true } }, label = { Text("Pace") })
    }
    Input(if (fromPace) "Pace (m:ss/${unit.label})" else "Finish time (h:mm:ss or m:ss)", time, { time = it })
    if (result == null) Text("Enter a positive distance up to 100 units and a valid time up to seven days.", color = MaterialTheme.colorScheme.error)
    else {
        Panel("YOUR PLAN", featured = true) {
            Text("${formatPace(result.pace(DistanceUnit.MILES))} /mi · ${formatPace(result.pace(DistanceUnit.KILOMETERS))} /km", style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("manual.pace.result"))
            Text("Finish ${formatDuration(result.seconds.roundToLong())}")
            Text("Even-pace estimates; rounded splits may differ by a second. A strict under-time requirement needs a margin.", style = MaterialTheme.typography.bodySmall)
        }
        Details("Mile/km split card") {
            result.splits(unit).forEach { split -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${String.format(Locale.US, "%.2f", split.distance)} ${unit.label}")
                Text(formatDuration(split.seconds))
            } }
        }
        SecondaryButton(onClick = { track(WorkoutKind.RUCK, result) }, enabled = !workoutActive && result.seconds >= 60) { Text("Use plan for a ruck") }
        if (kotlin.math.abs(result.meters - FOUR_MILE_METERS) < 1.0) SecondaryButton(onClick = { track(WorkoutKind.FOUR_MILE_RUN, result) }, enabled = !workoutActive && result.seconds in 60.0..59999.0) { Text("Use plan for a four-mile run") }
        if (workoutActive) Text("Finish the active workout before applying a new plan.")
    }
}

fun parseManualTime(value: String): Long? {
    if (!Regex("\\d{1,4}:[0-5]\\d(:[0-5]\\d)?").matches(value)) return null
    val parts = value.split(':').map(String::toLong)
    val seconds = if (parts.size == 3) parts[0] * 3600 + parts[1] * 60 + parts[2] else parts[0] * 60 + parts[1]
    return seconds.takeIf { it in 1..604800 }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.ManualChecklists(preferences: ManualPreferences, busy: Boolean, save: (ManualPreferences) -> Unit) {
    var checklist by rememberSaveable { mutableStateOf("ruck") }
    var itemText by rememberSaveable(checklist) { mutableStateOf("") }
    var editingId by rememberSaveable(checklist) { mutableStateOf<String?>(null) }
    var editing by rememberSaveable(checklist) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    Text("Before you step off", style = MaterialTheme.typography.headlineSmall)
    Text("Personal preparation lists. Edit them for your equipment and course instructions; checking a box does not establish eligibility.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { manualChecklistTitles.forEach { (key, title) ->
        FilterChip(checklist == key, { checklist = key }, label = { Text(title) })
    } }
    val items = preferences.checklists.getValue(checklist)
    fun update(values: List<ManualCheckItem>) = save(preferences.copy(checklists = preferences.checklists + (checklist to values)))
    Text("${items.count { it.checked }} of ${items.size} ready", fontWeight = FontWeight.SemiBold)
    TextButton(onClick = { editing = !editing; focusManager.clearFocus() }) { Text(if (editing) "Done editing" else "Edit checklist") }
    items.forEach { item -> key(item.id) {
        OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(item.checked, { checked -> update(items.map { if (it.id == item.id) it.copy(checked = checked) else it }) }, enabled = !busy, modifier = Modifier.semantics { contentDescription = item.text })
                Text(item.text, Modifier.weight(1f))
            }
            if (editing) FlowRow {
                TextButton(onClick = { editingId = item.id; itemText = item.text }, enabled = !busy) { Text("Edit item") }
                TextButton(onClick = { update(items.filterNot { it.id == item.id }) }, enabled = !busy) { Text("Remove item") }
            }
        } }
    } }
    if (editing) {
    OutlinedTextField(itemText, { if (it.length <= 200) itemText = it }, enabled = !busy, label = { Text(if (editingId == null) "New checklist item" else "Edit checklist item") }, modifier = Modifier.fillMaxWidth())
    SecondaryButton(onClick = {
        update(if (editingId == null) items + ManualCheckItem(UUID.randomUUID().toString(), itemText.trim()) else items.map { if (it.id == editingId) it.copy(text = itemText.trim()) else it })
        editingId = null; itemText = ""
        focusManager.clearFocus()
    }, enabled = !busy && itemText.isNotBlank() && (editingId != null || items.size < 60)) { Text(if (editingId == null) "Add item" else "Save item") }
    if (editingId != null) TextButton(onClick = { editingId = null; itemText = "" }) { Text("Cancel edit") }
    }
    TextButton(onClick = { update(items.map { it.copy(checked = false) }) }, enabled = !busy) { Text("Uncheck all") }
    Text("Changes save on this device and are included in JSON backups.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ColumnScope.ManualNotes(preferences: ManualPreferences, busy: Boolean, save: (ManualPreferences) -> Unit) {
    var draft by rememberSaveable(preferences.notes) { mutableStateOf(preferences.notes) }
    val focusManager = LocalFocusManager.current
    Text("My field notes", style = MaterialTheme.typography.headlineSmall)
    Text("Keep equipment observations, route notes and course instructions here. Personal notes are separate from official references.")
    OutlinedTextField(draft, { if (it.length <= 20000) draft = it }, enabled = !busy, label = { Text("Field notes") }, minLines = 6, modifier = Modifier.fillMaxWidth().testTag("manual.notes"))
    Text("${draft.length} / 20000 characters", style = MaterialTheme.typography.bodySmall)
    PrimaryButton(onClick = { val text = draft; save(preferences.copy(notes = text)); focusManager.clearFocus() }, enabled = !busy && draft != preferences.notes) { Text("Save notes") }
    Text(if (draft == preferences.notes) "Saved on this device · included in JSON backups" else "Unsaved changes · tap Save notes to keep them", style = MaterialTheme.typography.bodySmall)
}
