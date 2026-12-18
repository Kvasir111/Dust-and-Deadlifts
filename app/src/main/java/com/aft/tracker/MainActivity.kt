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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.view.WindowCompat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private var ruckRequest by mutableIntStateOf(0)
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

private enum class Tab(val title: String, val icon: Int, val selectedIcon: Int) {
    OVERVIEW("Overview", AppIcons.Dashboard, AppIcons.DashboardFilled), FITNESS("AFT", AppIcons.FitnessCenter, AppIcons.FitnessCenterFilled),
    BODY("Body", AppIcons.Straighten, AppIcons.StraightenFilled), RUCK("Track", AppIcons.Hiking, AppIcons.HikingFilled), MANUAL("Manual", AppIcons.MenuBook, AppIcons.MenuBookFilled)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackerApp(vm: TrackerViewModel = viewModel(), notificationRequest: Int = 0) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.OVERVIEW) }
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAchievements by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val useMenu = LocalDensity.current.fontScale > 1.3f || windowWidth < 360.dp || windowHeight < 480.dp
    val useRail = windowWidth >= 600.dp && !useMenu
    val mainNavigation = form == null && !showAchievements && !showSettings
    val manualState = rememberSaveableStateHolder()
    val navigationState = rememberWideNavigationRailState()
    LaunchedEffect(useMenu) { if (!useMenu) navigationState.collapse() }
    val settingsDetail = showSettings && settingsPage != null
    val badges = remember(state.data.fitness, state.data.body, state.data.rucks, state.data.eventPractice, state.data.training.lastBackupAt, state.data.achievementPreferences.firstBackupAt) { AchievementEngine.evaluate(state.data, vm.table) }
    var practiceTab by rememberSaveable { mutableStateOf(false) }
    var manualGuide by rememberSaveable { mutableStateOf<String?>(null) }
    var manualPracticeEvent by rememberSaveable { mutableStateOf(Event.MDL) }
    var manualWorkoutKind by rememberSaveable { mutableStateOf<WorkoutKind?>(null) }
    var manualWorkoutMeters by rememberSaveable { mutableStateOf<Double?>(null) }
    var manualWorkoutSeconds by rememberSaveable { mutableStateOf<Int?>(null) }
    var restoreConfirm by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::export) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let(vm::exportCsv) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::previewImport) }
    var formDirty by rememberSaveable { mutableStateOf(false) }
    var discardForm by rememberSaveable { mutableStateOf(false) }
    val closeForm = { form = null; formDirty = false; discardForm = false }
    val requestCloseForm = { if (!state.busy) { if (formDirty) discardForm = true else closeForm() } }
    val openForm: (String, String?) -> Unit = { type, id -> formDirty = false; discardForm = false; editId = id; form = type }
    LaunchedEffect(notificationRequest) { if (notificationRequest > 0) { tab = Tab.RUCK; form = null; showAchievements = false; showSettings = false } }

    LaunchedEffect(state.message) {
        state.message?.let {
            if (it == "AFT saved" || it == "Measurements saved" || it == "Event practice saved") form = null
            val undoId = state.undoId
            vm.clearMessage()
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar(it, actionLabel = if (undoId != null) "Undo" else null, duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed && undoId != null) vm.undoDelete(undoId)
            }
        }
    }
    BackHandler(tab != Tab.OVERVIEW && mainNavigation) { tab = Tab.OVERVIEW }
    BackHandler(showSettings) { if (!state.busy) { if (settingsPage != null) settingsPage = null else showSettings = false } }
    BackHandler(showAchievements) { showAchievements = false }
    BackHandler(form != null && !state.busy) { requestCloseForm() }
    if (discardForm && form != null) AlertDialog(
        onDismissRequest = { discardForm = false },
        title = { Text("Discard unsaved entry?") },
        text = { Text("Your changes have not been saved.") },
        confirmButton = { TextButton(onClick = closeForm) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discardForm = false }) { Text("Keep editing") } }
    )
    val toolbarTitle = when {
        form != null -> (if (editId == null) "New " else "Edit ") + when (form) {
            "fitness" -> "AFT"
            "practice" -> "event practice"
            else -> "measurements"
        }
        showSettings -> "Settings"
        showAchievements -> "Achievements"
        tab == Tab.MANUAL -> if (useMenu) "Manual" else "Field Manual"
        useMenu -> "Dust & DL"
        else -> "Dust & Deadlifts"
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text(toolbarTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (showSettings) IconButton(onClick = { if (settingsPage != null) settingsPage = null else showSettings = false }, enabled = !state.busy) { AppIcon(AppIcons.ArrowBack, if (settingsDetail) "Back to settings" else "Close settings") }
                    else if (showAchievements) IconButton(onClick = { showAchievements = false }) { AppIcon(AppIcons.ArrowBack, "Back") }
                    else if (form != null) IconButton(onClick = requestCloseForm, enabled = !state.busy) { AppIcon(AppIcons.ArrowBack, "Cancel entry") }
                    else if (useMenu) IconButton(onClick = { scope.launch { navigationState.expand() } }) { AppIcon(AppIcons.Menu, "Open navigation") }
                }, actions = {
                    if (mainNavigation) IconButton(onClick = { settingsPage = null; showSettings = true }, modifier = Modifier.testTag("settings.open")) {
                        AppIcon(AppIcons.Settings, "Settings")
                    }
                }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        },
        bottomBar = {
            if (mainNavigation && !settingsDetail && !useRail && !useMenu) BottomNavigation(tab) { tab = it; settingsPage = null }
        },
        snackbarHost = { SnackbarHost(snackbar) { data -> Snackbar(data, modifier = Modifier.testTag("app.snackbar")) } }
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (mainNavigation && !settingsDetail && useRail) WideNavigationRail {
                NavigationItems(tab, false) { tab = it; settingsPage = null }
            }
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                when {
                    state.loading -> LoadingIndicator(Modifier.padding(48.dp))
                    state.fatalError != null -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(state.fatalError!!)
                        PrimaryButton(onClick = { restoreConfirm = true }, enabled = !state.busy) { Text("Restore backup") }
                    }
                    showSettings -> Settings(state.data.profile, state.busy, vm::profile, vm::appearance, { export.launch("dust-and-deadlifts-backup-${LocalDate.now()}.json") }, { if (state.data.activeRuck != null) vm.report("Finish or discard your active workout before restoring a backup.") else restoreConfirm = true }, state.data.training, vm::training, { csv.launch("dust-and-deadlifts-history-${LocalDate.now()}.csv") }, state.data.achievementPreferences.celebrations, vm::achievementCelebrations, settingsPage, { settingsPage = it }, state.recoveryAvailable, vm::previewRecovery, state.data.personal, vm::personal, state.data)
                    showAchievements -> AchievementsScreen(badges)
                    else -> key(form, editId) {
                        when (form) {
                            "fitness" -> FitnessForm(state.data.profile.let { if (state.data.training.course.combatAft) it.copy(standard = Standard.COMBAT) else it }, state.data.fitness.find { it.id == editId }, vm.table, state.busy, vm::save, { formDirty = it })
                            "practice" -> EventPracticeForm(state.data.profile, state.data.eventPractice.find { it.id == editId }, vm.table, state.busy, vm::save, manualPracticeEvent, { formDirty = it })
                            "body" -> BodyForm(state.data.profile, state.data.body.find { it.id == editId }, state.busy, vm::save, { formDirty = it })
                            else -> when (tab) {
                                Tab.OVERVIEW -> Overview(state.data, vm.table, badges, { showAchievements = true }, { tab = Tab.FITNESS; openForm("fitness", null) }, { tab = Tab.BODY; openForm("body", null) }, { export.launch("dust-and-deadlifts-backup-${LocalDate.now()}.json") }, state.busy, vm::training, { showSettings = true; settingsPage = SettingsPage.GOALS }, { tab = Tab.MANUAL }, vm::personal,
                                    { event -> manualPracticeEvent = event; tab = Tab.FITNESS; practiceTab = true; openForm("practice", null) },
                                    { id -> manualGuide = id; tab = Tab.MANUAL })
                                Tab.FITNESS -> FitnessHistory(state.data.fitness, vm.table, { openForm("fitness", null) }, { openForm("fitness", it) }, { deleteId = it }, state.busy, state.data.eventPractice, practiceTab, { practiceTab = it }, { openForm("practice", null) }, { openForm("practice", it) })
                                Tab.BODY -> BodyHistory(state.data.body, state.data.profile.metric, { openForm("body", null) }, { openForm("body", it) }, { deleteId = it }, state.busy)
                                Tab.RUCK -> TrainingScreen(state.data, state.busy, vm::deleteRuck, vm::saveWorkout, vm::report, notificationRequest, manualWorkoutKind, manualWorkoutMeters, manualWorkoutSeconds)
                                Tab.MANUAL -> manualState.SaveableStateProvider("manual") {
                                    FieldManualScreen(state.data, state.busy, vm::manual,
                                        { event -> manualPracticeEvent = event; tab = Tab.FITNESS; practiceTab = true; openForm("practice", null) },
                                        { kind, plan ->
                                            manualWorkoutKind = kind; manualWorkoutMeters = plan?.meters; manualWorkoutSeconds = plan?.seconds?.roundToInt()
                                            tab = Tab.RUCK
                                        }, vm::wocs, vm::personal, manualGuide, { manualGuide = null })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (useMenu && mainNavigation && !settingsDetail) ModalWideNavigationRail(
        state = navigationState, hideOnCollapse = true,
        header = { IconButton(onClick = { scope.launch { navigationState.collapse() } }) { AppIcon(AppIcons.Close, "Close navigation") } }
    ) {
        NavigationItems(tab, true) { selected -> tab = selected; settingsPage = null; scope.launch { navigationState.collapse() } }
    }
    val newBadges = AchievementEngine.unseen(state.data, badges)
    if (!state.loading && state.fatalError == null && state.data.activeRuck == null && newBadges.isNotEmpty()) {
        AchievementCelebration(newBadges, state.busy, { vm.acknowledgeAchievements(newBadges.map { it.definition.id }.toSet()) }, {
            vm.acknowledgeAchievements(newBadges.map { it.definition.id }.toSet()); form = null; showSettings = false; showAchievements = true
        })
    }
    if (deleteId != null) AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Delete this record?") }, text = { Text("This removes the entry from your history. You can undo it from the confirmation message.") },
        confirmButton = { TextButton(onClick = { deleteId?.let(vm::delete); deleteId = null }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } })
    if (restoreConfirm) AlertDialog(onDismissRequest = { restoreConfirm = false }, title = { Text("Restore a backup?") }, text = { Text("Choose a JSON backup to preview its records. Then choose Merge or Replace. Nothing changes until you confirm.") },
        confirmButton = { TextButton(onClick = { restoreConfirm = false; restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Choose backup") } }, dismissButton = { TextButton(onClick = { restoreConfirm = false }) { Text("Cancel") } })
    state.importPreview?.let { preview -> ImportPreviewDialog(state.data, preview, state.busy, state.fatalError != null, vm::cancelImport, vm::confirmImport) }

}

@Composable
private fun NavigationItems(selectedTab: Tab, expanded: Boolean, select: (Tab) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Tab.entries.forEach { item ->
            WideNavigationRailItem(modifier = Modifier.testTag("navigation.${item.name}"), selected = selectedTab == item, onClick = { select(item) }, railExpanded = expanded,
                icon = { AppIcon(if (selectedTab == item) item.selectedIcon else item.icon, null) },
                label = { Text(item.title, fontWeight = if (selectedTab == item) FontWeight.Bold else FontWeight.Medium) })
        }
    }
}

@Composable
private fun BottomNavigation(selectedTab: Tab, select: (Tab) -> Unit) {
    ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { item ->
            ShortNavigationBarItem(modifier = Modifier.testTag("navigation.${item.name}"), selected = selectedTab == item, onClick = { select(item) },
                icon = { AppIcon(if (selectedTab == item) item.selectedIcon else item.icon, null) },
                label = { Text(item.title, fontWeight = if (selectedTab == item) FontWeight.Bold else FontWeight.Medium) })
        }
    }
}

@Composable
internal fun Page(scrollKey: Any? = Unit, content: @Composable ColumnScope.() -> Unit) {
    val scroll = key(scrollKey) { rememberScrollState() }
    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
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
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (featured) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = if (title == title.uppercase(Locale.US)) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
internal fun Metric(value: String, caption: String) {
    Text(value, style = if (LocalDensity.current.fontScale > 1.3f) MaterialTheme.typography.displaySmall.copy(fontSize = 28.sp, lineHeight = 36.sp) else MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
    Text(caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Overview(data: AppData, table: ScoreTable, badges: List<BadgeProgress>, achievements: () -> Unit, newFitness: () -> Unit, newBody: () -> Unit, export: () -> Unit, busy: Boolean, saveTraining: (TrainingPreferences) -> Unit, requirements: () -> Unit, trainingLibrary: () -> Unit, updatePersonal: (PersonalChange) -> Unit, practice: (Event) -> Unit, guide: (String) -> Unit) = Page {
    MonkeBanner(MonkeSection.OVERVIEW, compact = true)
    HolidayGreeting()
    UpdateBanner()
    OverviewEntryActions(newFitness, newBody, busy)
    ReadinessPanel(data, table, busy, saveTraining, requirements)
    TargetCountdown(data.personal, busy, updatePersonal)
    AftFocusPanel(data, table, updatePersonal, practice, guide)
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
        } ?: Text("Log your first AFT to see your score.")
    }
    Panel("LATEST BODY MEASUREMENTS") {
        body.firstOrNull()?.let { r ->
            Metric(r.ratioText, "Waist-to-height ratio · ${r.date}")
            Status(if (r.meetsThreshold) "Below 0.55 threshold" else "At or above 0.55 threshold", r.meetsThreshold)
            if (body.size > 1) Text("${decimal(r.ratio - body[1].ratio, 3)} ratio change from previous entry")
        } ?: Text("Log height and waist to start your trend.")
    }
    TextButton(onClick = achievements, modifier = Modifier.fillMaxWidth()) {
        AppIcon(AppIcons.EmojiEvents, null); Spacer(Modifier.width(8.dp)); Text("Achievements · ${badges.count { it.earned }} / ${badges.size}")
    }
    TrainingLibraryEntry(trainingLibrary)
    TrendsPanel(data, table)
    BackupHealthPanel(data, export, compact = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewEntryActions(fitness: () -> Unit, body: () -> Unit, busy: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton(onClick = fitness, enabled = !busy) { AppIcon(AppIcons.Add, null); Spacer(Modifier.width(8.dp)); Text("Log an AFT") }
        SecondaryButton(onClick = body, enabled = !busy, modifier = Modifier.align(Alignment.CenterVertically)) { Text("Log measurements") }
    }
}

@Composable
internal fun Status(text: String, good: Boolean) {
    Surface(color = if (good) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val color = if (good) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
            AppIcon(if (good) AppIcons.CheckCircle else AppIcons.Info, null, Modifier.size(18.dp), tint = color)
            Text(text, style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun FitnessHistory(records: List<FitnessRecord>, table: ScoreTable, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit, busy: Boolean, practice: List<EventPractice>, practiceTab: Boolean, selectPractice: (Boolean) -> Unit, addPractice: () -> Unit, editPractice: (String) -> Unit) = Page(scrollKey = practiceTab) {
    MonkeBanner(MonkeSection.AFT, compact = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !practiceTab, onClick = { selectPractice(false) }, label = { Text("Full tests") })
        FilterChip(selected = practiceTab, onClick = { selectPractice(true) }, label = { Text("Event practice") })
    }
    if (practiceTab) {
        PracticeHistory(practice, table, busy, addPractice, editPractice, delete)
    } else {
        PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log an AFT") }
        if (records.isEmpty()) MonkeEmpty("Every monke starts somewhere", "Log your first practice or record AFT. Your five-event history starts here.")
        records.sortedByDescending { it.date }.forEach { r ->
            Panel(r.date) {
                Text("${r.eventType.label} · ${r.standard.label} · age ${r.age}")
                Metric("${table.scores(r).sum()} / 500", "Total score")
                Status(if (table.passes(r)) "Meets AFT standard" else "Below AFT standard", table.passes(r))
                Details("Event breakdown", r.id) {
                    Event.entries.forEachIndexed { i, event ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(event.label, style = MaterialTheme.typography.bodyMedium)
                                Text("${if (event.timed) formatTime(r.results[i]) else r.results[i]} ${if (event.timed) "" else event.unit}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${table.scores(r)[i]} pts", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Text(r.tableVersion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (r.notes.isNotBlank()) Text(r.notes)
                }
                RecordActions({ edit(r.id) }, { delete(r.id) }, busy)
            }
        }
        Details("About AFT scoring") { Text("Standard five-event tests only. Profile exemptions and alternate aerobic events are not scored in this version.", style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun BodyHistory(records: List<BodyRecord>, metric: Boolean, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit, busy: Boolean) = Page {
    MonkeBanner(MonkeSection.BODY, compact = true)
    PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log measurements") }
    if (records.isEmpty()) MonkeEmpty("Meet your baseline", "First, get to know your monke. Log measurements to start your personal trend.")
    records.sortedByDescending { it.date }.forEach { r ->
        Panel(r.date) {
            Text(r.eventType.label, style = MaterialTheme.typography.labelMedium)
            Metric(r.ratioText, "Waist-to-height ratio")
            Status(if (r.meetsThreshold) "Below 0.55 threshold" else "At or above 0.55 threshold", r.meetsThreshold)
            Details("Measurements & notes", r.id) {
                val factor = if (metric) 2.54 else 1.0
                val unit = if (metric) "cm" else "in"
                Text("Height ${decimal(r.heightInches * factor)} $unit · Waist ${decimal(r.waistInches * factor)} $unit")
                r.weightPounds?.let { Text("Weight ${decimal(if (metric) it * 0.45359237 else it)} ${if (metric) "kg" else "lb"}") }
                r.bodyFatPercent?.let { Text("Measured body fat ${decimal(it)}%") }
                if (r.notes.isNotBlank()) Text(r.notes)
            }
            RecordActions({ edit(r.id) }, { delete(r.id) }, busy)
        }
    }
    Details("How waist-to-height ratio works") {
        Text("Waist ÷ height, using the same unit. The threshold is less than 0.55; feedback uses the unrounded ratio.")
        Text("Body fat percentage is a separate, optional measured value. Follow official measurement and recording procedures for assessments.", style = MaterialTheme.typography.bodyMedium)
    }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrimaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val height = ButtonDefaults.MediumContainerHeight
    Button(onClick = onClick, modifier = modifier.heightIn(min = height), enabled = enabled,
        shapes = ButtonDefaults.shapesFor(height), contentPadding = ButtonDefaults.contentPaddingFor(height)) {
        ProvideTextStyle(ButtonDefaults.textStyleFor(height)) { content() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SecondaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled,
        shapes = ButtonDefaults.shapes(), contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface), content = content)
}

@Composable
internal fun Input(label: String, value: String, change: (String) -> Unit, error: String? = null, hint: String? = null, keyboard: KeyboardType = KeyboardType.Text, enabled: Boolean = true) {
    OutlinedTextField(value = value, onValueChange = change, label = { Text(label) }, modifier = Modifier.fillMaxWidth().testTag("input.$label"),
        singleLine = true, enabled = enabled, isError = error != null,
        supportingText = if (error != null || hint != null) ({ Text(error ?: hint.orEmpty()) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

@Composable
internal fun StandardPicker(standard: Standard, change: (Standard) -> Unit, enabled: Boolean = true) {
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
private fun FitnessForm(profile: Profile, existing: FitnessRecord?, table: ScoreTable, busy: Boolean, save: (FitnessRecord) -> Unit, dirtyChanged: (Boolean) -> Unit) {
    var date by rememberSaveable { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var age by rememberSaveable { mutableStateOf((existing?.age ?: profile.age).toString()) }
    var standard by rememberSaveable { mutableStateOf(existing?.standard ?: profile.standard) }
    var values by rememberSaveable { mutableStateOf(Event.entries.mapIndexed { i, e -> existing?.results?.get(i)?.let { if (e.timed) formatTime(it) else it.toString() } ?: "" }) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var eventType by rememberSaveable { mutableStateOf(existing?.eventType ?: EventType.PRACTICE) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    ReportEntryChanges(listOf(date, age, standard.name, eventType.name, notes) + values, dirtyChanged)
    val parsed = Event.entries.mapIndexed { i, e -> if (e.timed) parseTime(values[i]) else values[i].toIntOrNull()?.takeIf { it in 0..1000 } }
    val ageNumber = age.toIntOrNull()?.takeIf { it in 17..120 }
    val valid = validDate(date) && ageNumber != null && parsed.all { it != null }
    val preview = if (valid) FitnessRecord(existing?.id ?: "preview", date, ageNumber, standard, parsed.filterNotNull(), notes) else null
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
        PrimaryButton(onClick = { submitted = true; if (valid) save(FitnessRecord(id = existing?.id ?: java.util.UUID.randomUUID().toString(), date = date, age = ageNumber, standard = standard, results = parsed.filterNotNull(), notes = notes, eventType = eventType)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save AFT") }
        Text("Scoring tables effective June 1, 2025. This personal tracker does not submit results to Army systems.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun NotesInput(value: String, change: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(value = value, onValueChange = { if (it.length <= 2000) change(it) }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, enabled = enabled)
}

@Composable
private fun BodyForm(profile: Profile, existing: BodyRecord?, busy: Boolean, save: (BodyRecord) -> Unit, dirtyChanged: (Boolean) -> Unit) {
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
    ReportEntryChanges(listOf(date, height, waist, weight, fat, notes, eventType.name), dirtyChanged)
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
        PrimaryButton(onClick = { submitted = true; if (valid) save(BodyRecord(id = existing?.id ?: java.util.UUID.randomUUID().toString(), date = date, heightInches = h, waistInches = w, weightPounds = mass, bodyFatPercent = bf, notes = notes, eventType = eventType)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save measurements") }
    }
}
