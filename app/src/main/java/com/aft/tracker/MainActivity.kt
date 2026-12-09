package com.aft.tracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.view.WindowCompat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var ruckRequest by mutableStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent.action == "open_ruck") ruckRequest++
        setContent {
            val vm: TrackerViewModel = viewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val dark = state.data.profile.appearance.isDark(isSystemInDarkTheme())
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            TrackerTheme(state.data.profile.appearance) { TrackerApp(vm, ruckRequest) }
        }
    }

    override fun onStart() {
        super.onStart()
        Updates.get(applicationContext).start()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == "open_ruck") ruckRequest++
    }
}

private enum class Tab(val title: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Outlined.Dashboard), FITNESS("AFT", Icons.Outlined.FitnessCenter),
    BODY("Body", Icons.Outlined.Straighten), RUCK("Track", Icons.Outlined.Hiking), SETTINGS("Settings", Icons.Outlined.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerApp(vm: TrackerViewModel = viewModel(), notificationRequest: Int = 0) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.OVERVIEW) }
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAchievements by rememberSaveable { mutableStateOf(false) }
    val badges = remember(state.data.fitness, state.data.body, state.data.rucks, state.data.training.lastBackupAt, state.data.achievementPreferences.firstBackupAt) { AchievementEngine.evaluate(state.data, vm.table) }
    var restoreConfirm by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::export) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let(vm::exportCsv) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::restore) }
    val openForm: (String, String?) -> Unit = { type, id -> editId = id; form = type }
    LaunchedEffect(notificationRequest) { if (notificationRequest > 0) { tab = Tab.RUCK; form = null; showAchievements = false } }

    LaunchedEffect(state.message) {
        state.message?.let {
            if (it == "AFT saved" || it == "Measurements saved") form = null
            vm.clearMessage()
            scope.launch { snackbar.showSnackbar(it) }
        }
    }
    BackHandler(showAchievements) { showAchievements = false }
    BackHandler(form != null && !state.busy) { form = null }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(if (form != null) (if (editId == null) "New " else "Edit ") + (if (form == "fitness") "AFT" else "measurements") else if (showAchievements) "Achievements" else "Dust & Deadlifts", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (showAchievements) IconButton(onClick = { showAchievements = false }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                    else if (form != null) IconButton(onClick = { form = null }, enabled = !state.busy) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Cancel entry") }
                }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
        bottomBar = {
            if (form == null && !showAchievements) BottomNavigation(tab) { tab = it }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.padding(48.dp))
                state.fatalError != null -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(state.fatalError!!)
                    PrimaryButton(onClick = { restoreConfirm = true }, enabled = !state.busy) { Text("Restore backup") }
                }
                showAchievements -> AchievementsScreen(badges)
                else -> key(form, editId) {
                    when (form) {
                        "fitness" -> FitnessForm(state.data.profile.let { if (state.data.training.course.combatAft) it.copy(standard = Standard.COMBAT) else it }, state.data.fitness.find { it.id == editId }, vm.table, state.busy, vm::save)
                        "body" -> BodyForm(state.data.profile, state.data.body.find { it.id == editId }, state.busy, vm::save)
                        else -> when (tab) {
                            Tab.OVERVIEW -> Overview(state.data, vm.table, badges, { showAchievements = true }, { tab = Tab.FITNESS; openForm("fitness", null) }, { tab = Tab.BODY; openForm("body", null) }, { export.launch("dust-and-deadlifts-backup-${LocalDate.now()}.json") })
                            Tab.FITNESS -> FitnessHistory(state.data.fitness, vm.table, { openForm("fitness", null) }, { openForm("fitness", it) }, { deleteId = it }, state.busy)
                            Tab.BODY -> BodyHistory(state.data.body, state.data.profile.metric, { openForm("body", null) }, { openForm("body", it) }, { deleteId = it }, state.busy)
                            Tab.RUCK -> TrainingScreen(state.data, state.busy, vm::deleteRuck, vm::saveWorkout, vm::report, notificationRequest)
                            Tab.SETTINGS -> Settings(state.data.profile, state.busy, vm::profile, vm::appearance, { export.launch("dust-and-deadlifts-backup-${LocalDate.now()}.json") }, { if (state.data.activeRuck != null) vm.report("Finish or discard your active workout before restoring a backup.") else restoreConfirm = true }, state.data.training, vm::training, { csv.launch("dust-and-deadlifts-history-${LocalDate.now()}.csv") }, state.data.achievementPreferences.celebrations, vm::achievementCelebrations)
                        }
                    }
                }
            }
        }
    }
    val newBadges = AchievementEngine.unseen(state.data, badges)
    if (!state.loading && state.fatalError == null && state.data.activeRuck == null && newBadges.isNotEmpty()) {
        AchievementCelebration(newBadges, state.busy, { vm.acknowledgeAchievements(newBadges.map { it.definition.id }.toSet()) }, {
            vm.acknowledgeAchievements(newBadges.map { it.definition.id }.toSet()); form = null; showAchievements = true
        })
    }
    if (deleteId != null) AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Delete this record?") }, text = { Text("This removes the entry from your history. Export a backup first if you want to keep a copy.") },
        confirmButton = { TextButton(onClick = { deleteId?.let(vm::delete); deleteId = null }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } })
    if (restoreConfirm) AlertDialog(onDismissRequest = { restoreConfirm = false }, title = { Text("Restore a backup?") }, text = { Text("Choose a Dust & Deadlifts JSON backup. A valid backup replaces all current records and your profile. Export your current data first if you want to keep it.") },
        confirmButton = { TextButton(onClick = { restoreConfirm = false; restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Choose backup") } }, dismissButton = { TextButton(onClick = { restoreConfirm = false }) { Text("Cancel") } })
}

@Composable
private fun BottomNavigation(selectedTab: Tab, select: (Tab) -> Unit) {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    if ((LocalDensity.current.fontScale > 1.15f || windowWidth < 380.dp) && windowWidth < 600.dp) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.navigationBarsPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Tab.entries.chunked(2).forEach { tabs ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabs.forEach { item ->
                            val active = selectedTab == item
                            Surface(onClick = { select(item) }, shape = MaterialTheme.shapes.small,
                                color = if (active) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface,
                                contentColor = if (active) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp).semantics { selected = active; role = Role.Tab }) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(item.icon, null, Modifier.size(24.dp))
                                    Text(item.title, style = MaterialTheme.typography.labelLarge, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                    }
                }
            }
        }
    } else NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Tab.entries.forEach { item -> NavigationBarItem(selected = selectedTab == item, onClick = { select(item) }, icon = { Icon(item.icon, null) },
            label = { Text(item.title, fontWeight = if (selectedTab == item) FontWeight.Bold else FontWeight.Normal) },
            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.tertiaryContainer, selectedIconColor = MaterialTheme.colorScheme.onTertiaryContainer,
                selectedTextColor = MaterialTheme.colorScheme.onSurface, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant)) }
    }
}

@Composable
internal fun Page(scrollKey: Any? = Unit, content: @Composable ColumnScope.() -> Unit) {
    val scroll = key(scrollKey) { rememberScrollState() }
    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp), content = content)
}

@Composable
internal fun Heading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Panel(title: String, featured: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        if (featured) Box(Modifier.fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.tertiaryContainer))
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = if (title == title.uppercase(Locale.US)) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
internal fun Metric(value: String, caption: String) {
    Text(value, style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace)
    Text(caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Overview(data: AppData, table: ScoreTable, badges: List<BadgeProgress>, achievements: () -> Unit, newFitness: () -> Unit, newBody: () -> Unit, export: () -> Unit) = Page {
    MonkeBanner(MonkeSection.OVERVIEW)
    UpdateBanner()
    SecondaryButton(onClick = achievements, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Outlined.EmojiEvents, null); Spacer(Modifier.width(8.dp)); Text("Achievements · ${badges.count { it.earned }} / ${badges.size}")
    }
    TrendsPanel(data, table)
    CourseOverview(data, table, export)
    val fitness = data.fitness.sortedByDescending { it.date }
    val body = data.body.sortedByDescending { it.date }
    Panel("LATEST ARMY FITNESS TEST", featured = true) {
        fitness.firstOrNull()?.let { r ->
            Metric("${table.scores(r).sum()} / 500", "${r.date} · ${r.standard.label} · age ${r.age}")
            Status(if (table.passes(r)) "Meets AFT standard" else "Below AFT standard", table.passes(r))
            if (fitness.size > 1) {
                val change = table.scores(r).sum() - table.scores(fitness[1]).sum()
                Text("${if (change >= 0) "+" else ""}$change points from previous test")
                if (r.age != fitness[1].age || r.standard != fitness[1].standard) Text("Scoring age or standard differs between tests.", style = MaterialTheme.typography.bodySmall)
            }
        } ?: Text("Your next evolution starts with a baseline. Log all five AFT events to see your score.")
        PrimaryButton(onClick = newFitness, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text("Log an AFT") }
    }
    Panel("LATEST BODY MEASUREMENTS") {
        body.firstOrNull()?.let { r ->
            Metric(r.ratioText, "Waist-to-height ratio · ${r.date}")
            Status(if (r.meetsThreshold) "Below 0.55 threshold" else "At or above 0.55 threshold", r.meetsThreshold)
            if (body.size > 1) Text("${decimal(r.ratio - body[1].ratio, 3)} ratio change from previous entry")
        } ?: Text("Know your monke: record height and waist to track your ratio over time.")
        SecondaryButton(onClick = newBody, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text("Log measurements") }
    }
    Text("Stored on this device. No account required. Use Settings to export a backup.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Status(text: String, good: Boolean) {
    Surface(color = if (good) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val color = if (good) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
            Icon(if (good) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null, Modifier.size(18.dp), tint = color)
            Text(text, style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun FitnessHistory(records: List<FitnessRecord>, table: ScoreTable, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit, busy: Boolean) = Page {
    MonkeBanner(MonkeSection.AFT)
    PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log an AFT") }
    if (records.isEmpty()) MonkeEmpty("Every monke starts somewhere", "Log your first practice or record AFT. Your five-event history starts here.")
    records.sortedByDescending { it.date }.forEach { r ->
        Panel(r.date) {
            Text("${r.eventType.label} · ${r.standard.label} · age ${r.age}")
            Metric("${table.scores(r).sum()} / 500", r.tableVersion)
            Status(if (table.passes(r)) "Meets AFT standard" else "Below AFT standard", table.passes(r))
            Event.entries.forEachIndexed { i, event ->
                Text("${event.label}: ${if (event.timed) formatTime(r.results[i]) else r.results[i]} ${if (event.timed) "" else event.unit} · ${table.scores(r)[i]} pts")
            }
            if (r.notes.isNotBlank()) Text(r.notes)
            RecordActions({ edit(r.id) }, { delete(r.id) }, busy)
        }
    }
    Text("Standard five-event tests only. Profile exemptions and alternate aerobic events are not scored in this version.", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun BodyHistory(records: List<BodyRecord>, metric: Boolean, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit, busy: Boolean) = Page {
    MonkeBanner(MonkeSection.BODY)
    PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log measurements") }
    Panel("WAIST ÷ HEIGHT") { Text("Both measurements use the same unit. The Army threshold is less than 0.55. Body fat percentage is an optional measured value, separate from WHtR.") }
    if (records.isEmpty()) MonkeEmpty("Meet your baseline", "First, get to know your monke. Log measurements to start your personal trend.")
    records.sortedByDescending { it.date }.forEach { r ->
        Panel(r.date) {
            Text(r.eventType.label, style = MaterialTheme.typography.labelMedium)
            Metric(r.ratioText, "Waist-to-height ratio")
            Status(if (r.meetsThreshold) "Below 0.55 threshold" else "At or above 0.55 threshold", r.meetsThreshold)
            val factor = if (metric) 2.54 else 1.0
            val unit = if (metric) "cm" else "in"
            Text("Height ${decimal(r.heightInches * factor)} $unit · Waist ${decimal(r.waistInches * factor)} $unit")
            r.weightPounds?.let { Text("Weight ${decimal(if (metric) it * 0.45359237 else it)} ${if (metric) "kg" else "lb"}") }
            r.bodyFatPercent?.let { Text("Measured body fat ${decimal(it)}%") }
            if (r.notes.isNotBlank()) Text(r.notes)
            RecordActions({ edit(r.id) }, { delete(r.id) }, busy)
        }
    }
    Text("Ratios display to three decimals. Threshold feedback uses the unrounded ratio; follow official measurement and recording procedures for assessments.", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun RecordActions(edit: () -> Unit, delete: () -> Unit, busy: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryButton(onClick = edit, enabled = !busy) { Text("Edit") }
        TextButton(onClick = delete, enabled = !busy) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    }
}

private fun decimal(value: Double, places: Int = 1) = String.format(Locale.US, "%.${places}f", value)
private fun preciseMeasurement(value: Double, factor: Double) = java.math.BigDecimal.valueOf(value).multiply(java.math.BigDecimal.valueOf(factor)).stripTrailingZeros().toPlainString()

@Composable
internal fun PrimaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled, shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp), content = content)
}

@Composable
internal fun SecondaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled, shape = MaterialTheme.shapes.small, content = content)
}

@Composable
internal fun Input(label: String, value: String, change: (String) -> Unit, error: String? = null, hint: String? = null, keyboard: KeyboardType = KeyboardType.Text, enabled: Boolean = true) {
    OutlinedTextField(value = value, onValueChange = change, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, enabled = enabled, isError = error != null,
        supportingText = if (error != null || hint != null) ({ Text(error ?: hint.orEmpty()) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

@Composable
private fun StandardPicker(standard: Standard, change: (Standard) -> Unit, enabled: Boolean = true) {
    Column {
        Text("Scoring standard", style = MaterialTheme.typography.titleSmall)
        Standard.entries.forEach { s ->
            Surface(onClick = { change(s) }, enabled = enabled, color = Color.Transparent, modifier = Modifier.fillMaxWidth().semantics { selected = standard == s; role = Role.RadioButton }) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    RadioButton(selected = standard == s, onClick = null, enabled = enabled)
                    Text(s.label, Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun FitnessForm(profile: Profile, existing: FitnessRecord?, table: ScoreTable, busy: Boolean, save: (FitnessRecord) -> Unit) {
    var date by rememberSaveable { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var age by rememberSaveable { mutableStateOf((existing?.age ?: profile.age).toString()) }
    var standard by rememberSaveable { mutableStateOf(existing?.standard ?: profile.standard) }
    var values by rememberSaveable { mutableStateOf(Event.entries.mapIndexed { i, e -> existing?.results?.get(i)?.let { if (e.timed) formatTime(it) else it.toString() } ?: "" }) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var eventType by rememberSaveable { mutableStateOf(existing?.eventType ?: EventType.PRACTICE) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val parsed = Event.entries.mapIndexed { i, e -> if (e.timed) parseTime(values[i]) else values[i].toIntOrNull()?.takeIf { it in 0..1000 } }
    val ageNumber = age.toIntOrNull()?.takeIf { it in 17..120 }
    val valid = validDate(date) && ageNumber != null && parsed.all { it != null }
    val preview = if (valid) FitnessRecord(existing?.id ?: "preview", date, ageNumber!!, standard, parsed.filterNotNull(), notes) else null
    Page {
        Text("Enter the raw results. Points calculate from your scoring standard and age on the test date.")
        EventTypePicker(eventType, { eventType = it }, !busy)
        Input("Test date", date, { date = it }, if (submitted && !validDate(date)) "Use YYYY-MM-DD, today or earlier" else null, "YYYY-MM-DD", enabled = !busy)
        Input("Age on test date", age, { age = it }, if (submitted && ageNumber == null) "Enter an age from 17 to 120" else null, keyboard = KeyboardType.Number, enabled = !busy)
        StandardPicker(standard, { standard = it }, !busy)
        Event.entries.forEachIndexed { i, e ->
            Input("${e.label} (${e.unit})", values[i], { v -> values = values.toMutableList().also { it[i] = v } },
                if (submitted && parsed[i] == null) (if (e.timed) "Enter m:ss, for example 2:05" else "Enter a whole number from 0 to 1000") else null,
                if (e.timed) "Minutes:seconds, for example 2:05" else if (e == Event.MDL) "Total weight including the hex bar" else "Correctly completed repetitions",
                if (e.timed) KeyboardType.Text else KeyboardType.Number, !busy)
        }
        NotesInput(notes, { notes = it }, !busy)
        preview?.let { r -> Panel("LIVE SCORE") {
            Metric("${table.scores(r).sum()} / 500", "${standard.requiredTotal} total required · at least 60 in every event")
            Text(table.scores(r).mapIndexed { i, points -> "${Event.entries[i].name}: $points" }.joinToString(" · "))
            Status(if (table.passes(r)) "Meets AFT standard" else "Below AFT standard", table.passes(r))
        } }
        if (submitted && !valid) Text("Check the highlighted fields above.", color = MaterialTheme.colorScheme.error)
        PrimaryButton(onClick = { submitted = true; if (valid) save(FitnessRecord(id = existing?.id ?: java.util.UUID.randomUUID().toString(), date = date, age = ageNumber!!, standard = standard, results = parsed.filterNotNull(), notes = notes, eventType = eventType)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save AFT") }
        Text("Scoring tables effective June 1, 2025. This personal tracker does not submit results to Army systems.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun NotesInput(value: String, change: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(value = value, onValueChange = { if (it.length <= 2000) change(it) }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, enabled = enabled)
}

@Composable
private fun BodyForm(profile: Profile, existing: BodyRecord?, busy: Boolean, save: (BodyRecord) -> Unit) {
    // Units are fixed for an entry; changing profile preferences cannot reinterpret saved measurements.
    val metric = profile.metric
    val lengthFactor = if (metric) 2.54 else 1.0
    val weightFactor = if (metric) 0.45359237 else 1.0
    val unit = if (metric) "cm" else "in"
    var date by rememberSaveable { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    val initialHeight = existing?.let { preciseMeasurement(it.heightInches, lengthFactor) }.orEmpty()
    val initialWaist = existing?.let { preciseMeasurement(it.waistInches, lengthFactor) }.orEmpty()
    val initialWeight = existing?.weightPounds?.let { preciseMeasurement(it, weightFactor) }.orEmpty()
    var height by rememberSaveable { mutableStateOf(initialHeight) }
    var waist by rememberSaveable { mutableStateOf(initialWaist) }
    var weight by rememberSaveable { mutableStateOf(initialWeight) }
    var fat by rememberSaveable { mutableStateOf(existing?.bodyFatPercent?.toString().orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var eventType by rememberSaveable { mutableStateOf(existing?.eventType ?: EventType.PRACTICE) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val h = (if (existing != null && height == initialHeight) existing.heightInches else height.toDoubleOrNull()?.div(lengthFactor))?.takeIf { it in 36.0..100.0 }
    val w = (if (existing != null && waist == initialWaist) existing.waistInches else waist.toDoubleOrNull()?.div(lengthFactor))?.takeIf { it in 10.0..100.0 }
    val mass = (if (existing != null && weight == initialWeight) existing.weightPounds else weight.toDoubleOrNull()?.div(weightFactor))?.takeIf { it in 40.0..1000.0 }
    val bf = fat.toDoubleOrNull()?.takeIf { it in 1.0..75.0 }
    val valid = validDate(date) && h != null && w != null && (weight.isBlank() || mass != null) && (fat.isBlank() || bf != null)
    Page {
        Text("Enter height and waist in $unit. You can change your preferred units in Settings.")
        EventTypePicker(eventType, { eventType = it }, !busy)
        Input("Measurement date", date, { date = it }, if (submitted && !validDate(date)) "Use YYYY-MM-DD, today or earlier" else null, "YYYY-MM-DD", enabled = !busy)
        Input("Height ($unit)", height, { height = it }, if (submitted && h == null) "Enter a height between ${decimal(36 * lengthFactor)} and ${decimal(100 * lengthFactor)} $unit" else null, keyboard = KeyboardType.Decimal, enabled = !busy)
        Input("Waist ($unit)", waist, { waist = it }, if (submitted && w == null) "Enter a waist between ${decimal(10 * lengthFactor)} and ${decimal(100 * lengthFactor)} $unit" else null, keyboard = KeyboardType.Decimal, enabled = !busy)
        Input("Weight (${if (metric) "kg" else "lb"}, optional)", weight, { weight = it }, if (submitted && weight.isNotBlank() && mass == null) "Enter a weight between ${decimal(40 * weightFactor)} and ${decimal(1000 * weightFactor)}" else null, keyboard = KeyboardType.Decimal, enabled = !busy)
        Input("Measured body fat (%, optional)", fat, { fat = it }, if (submitted && fat.isNotBlank() && bf == null) "Enter a percentage from 1 to 75" else null, "From a separate assessment; WHtR is not body fat percentage", KeyboardType.Decimal, !busy)
        NotesInput(notes, { notes = it }, !busy)
        if (h != null && w != null) Panel("YOUR RATIO") {
            val preview = BodyRecord(date = date, heightInches = h, waistInches = w)
            Metric(preview.ratioText, "Waist ÷ height · threshold < 0.55")
            Status(if (preview.meetsThreshold) "Below 0.55 threshold" else "At or above 0.55 threshold", preview.meetsThreshold)
            Text("The display rounds to three decimals. Threshold feedback uses the calculation before display rounding.", style = MaterialTheme.typography.bodySmall)
        }
        if (submitted && !valid) Text("Check the highlighted fields above.", color = MaterialTheme.colorScheme.error)
        PrimaryButton(onClick = { submitted = true; if (valid) save(BodyRecord(id = existing?.id ?: java.util.UUID.randomUUID().toString(), date = date, heightInches = h!!, waistInches = w!!, weightPounds = mass, bodyFatPercent = bf, notes = notes, eventType = eventType)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save measurements") }
    }
}

@Composable
private fun Settings(profile: Profile, busy: Boolean, save: (Profile) -> Unit, appearance: (AppearanceMode) -> Unit, export: () -> Unit, restore: () -> Unit, training: TrainingPreferences, saveTraining: (TrainingPreferences) -> Unit, csv: () -> Unit, celebrations: Boolean, saveCelebrations: (Boolean) -> Unit) {
    var age by rememberSaveable(profile.age) { mutableStateOf(profile.age.toString()) }
    var standard by rememberSaveable(profile.standard) { mutableStateOf(profile.standard) }
    var metric by rememberSaveable(profile.metric) { mutableStateOf(profile.metric) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val ageNumber = age.toIntOrNull()?.takeIf { it in 17..120 }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Page {
        MonkeBanner(MonkeSection.SETTINGS)
        UpdateSettings()
        Text("Defaults for new entries. Each saved test keeps its own age and standard.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        TrainingSettings(training, profile.metric, busy, saveTraining)
        Panel("ACHIEVEMENTS") {
            LabeledSwitch("Achievement celebrations", "Show a small celebration when a new badge is earned. Progress is always tracked.", celebrations, saveCelebrations, !busy)
        }
        Panel("APPEARANCE") {
            Text("Changes apply and save immediately.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.selectableGroup()) {
                AppearanceMode.entries.forEach { mode ->
                    Surface(onClick = { appearance(mode) }, enabled = !busy, color = Color.Transparent,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { selected = profile.appearance == mode; role = Role.RadioButton }) {
                        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected = profile.appearance == mode, onClick = null, enabled = !busy)
                            Column {
                                Text(mode.label, fontWeight = FontWeight.SemiBold)
                                Text(mode.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        Input("Default test age", age, { age = it }, if (submitted && ageNumber == null) "Enter an age from 17 to 120" else null, keyboard = KeyboardType.Number, enabled = !busy)
        StandardPicker(standard, { standard = it }, !busy)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) { Text("Metric body measurements", fontWeight = FontWeight.SemiBold); Text(if (metric) "Centimeters and kilograms" else "Inches and pounds") }
            Switch(checked = metric, onCheckedChange = { metric = it }, enabled = !busy, modifier = Modifier.semantics { contentDescription = "Metric body measurements" })
        }
        Text("Deadlift results always use pounds to match the scoring table.")
        PrimaryButton(onClick = { submitted = true; if (ageNumber != null) save(profile.copy(age = ageNumber, standard = standard, metric = metric)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save profile") }
        Panel("YOUR DATA") {
            Text("Records are saved in this app's private storage. No analytics or account. Only optional GitHub update checks use the network; your fitness data is never uploaded. Uninstalling removes them; export a backup to keep a copy. Backups contain your measurements in plain text.")
            SecondaryButton(onClick = export, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Export JSON backup") }
            SecondaryButton(onClick = csv, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Export CSV history") }
            Text("CSV is for your own spreadsheet or optional sharing. Use JSON for a restorable backup.", style = MaterialTheme.typography.bodySmall)
            SecondaryButton(onClick = restore, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Restore JSON backup") }
        }
        Panel("SCORING & SOURCES") {
            Text("AFT: supplied scoring PDF, effective June 1, 2025. General standard: 300 total, 60 per event. Combat standard: 350 total, 60 per event, using M | C columns.")
            Text("WHtR: Army Directive 2026-13; threshold less than 0.55. This version tracks the standard five-event AFT and personal measurements. It does not assess medical exemptions or profile-specific requirements.")
            TextButton(onClick = { uri.openUri("https://www.army.mil/aft/") }) { Text("Army AFT guidance", softWrap = true) }
            TextButton(onClick = { uri.openUri("https://www.army.mil/tellyourformation/index.html") }) { Text("Army body composition guidance", softWrap = true) }
            Text("Dust & Deadlifts · ${BuildConfig.VERSION_NAME} · Independent personal tracker", style = MaterialTheme.typography.bodySmall)
        }
    }
}
