package com.aft.tracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.view.WindowCompat
import java.time.LocalDate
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
            TrackerTheme(state.data.profile.appearance) {
                CompositionLocalProvider(LocalDateStyle provides state.data.profile.dateStyle) { TrackerApp(vm, ruckRequest) }
            }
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackerApp(vm: TrackerViewModel = viewModel(), notificationRequest: Int = 0) {
    val state by vm.state.collectAsStateWithLifecycle()
    // GPS updates arrive every second. Screens that do not show the live workout get this stable copy.
    val records = state.data.let { d -> remember(d.profile, d.fitness, d.body, d.rucks, d.training, d.achievementPreferences, d.eventPractice, d.manual, d.personal) { d.withoutActive() } }
    val workoutActive = state.data.activeRuck != null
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
    val badges = remember(records) { AchievementEngine.evaluate(records, vm.table) }
    var fitnessView by rememberSaveable { mutableStateOf(FitnessView.TESTS) }
    var testDayValues by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val testDays = LocalContext.current.let { remember { TestDayStore(it) } }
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
    val closeForm = { form = null; testDayValues = null; formDirty = false; discardForm = false }
    val requestCloseForm = { if (!state.busy) { if (formDirty) discardForm = true else closeForm() } }
    val openForm: (String, String?) -> Unit = { type, id -> formDirty = false; discardForm = false; testDayValues = null; editId = id; form = type }
    LaunchedEffect(notificationRequest) { if (notificationRequest > 0) { tab = Tab.RUCK; form = null; showAchievements = false; showSettings = false } }

    LaunchedEffect(state.message) {
        state.message?.let {
            if (it == "AFT saved" || it == "Measurements saved" || it == "Event practice saved") { form = null; if (testDayValues != null && it == "AFT saved") { testDays.clear(); testDayValues = null } }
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
        form == "testday" -> "Test day"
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
                    showSettings -> Settings(records.profile, state.busy, vm::profile, vm::appearance, { export.launch("dust-and-deadlifts-backup-${LocalDate.now()}.json") }, { if (state.data.activeRuck != null) vm.report("Finish or discard your active workout before restoring a backup.") else restoreConfirm = true }, records.training, vm::training, { csv.launch("dust-and-deadlifts-history-${LocalDate.now()}.csv") }, state.data.achievementPreferences.celebrations, vm::achievementCelebrations, settingsPage, { settingsPage = it }, state.recoveryAvailable, vm::previewRecovery, records.personal, vm::personal, records, vm::report)
                    showAchievements -> AchievementsScreen(badges)
                    else -> key(form, editId) {
                        when (form) {
                            "testday" -> TestDayScreen(records.profile.age, records.planningStandard, vm.table, remember(records) { weightStart(records, vm.table, records.profile.age, records.planningStandard) },
                                { values -> openForm("fitness", null); testDayValues = values }, closeForm)
                            "fitness" -> FitnessForm(state.data.profile.let { if (state.data.training.course.combatAft) it.copy(standard = Standard.COMBAT) else it }, state.data.fitness.find { it.id == editId }, vm.table, state.busy, vm::save, { formDirty = it }, testDayValues)
                            "practice" -> EventPracticeForm(state.data.profile, state.data.eventPractice.find { it.id == editId }, vm.table, state.busy, vm::save, manualPracticeEvent, { formDirty = it },
                                remember(records) { weightStart(records, vm.table, records.profile.age, records.planningStandard) })
                            "body" -> BodyForm(state.data.profile, state.data.body.find { it.id == editId }, state.busy, vm::save, { formDirty = it })
                            else -> when (tab) {
                                Tab.OVERVIEW -> Overview(records, vm.table, badges, { showAchievements = true }, { tab = Tab.FITNESS; openForm("fitness", null) }, { tab = Tab.BODY; openForm("body", null) }, { export.launch("dust-and-deadlifts-backup-${LocalDate.now()}.json") }, state.busy, vm::training, { showSettings = true; settingsPage = SettingsPage.GOALS }, { tab = Tab.MANUAL }, vm::personal,
                                    { event -> manualPracticeEvent = event; tab = Tab.FITNESS; fitnessView = FitnessView.PRACTICE; openForm("practice", null) },
                                    { id -> manualGuide = id; tab = Tab.MANUAL })
                                Tab.FITNESS -> FitnessHistory(records, vm.table, fitnessView, { fitnessView = it }, { openForm("fitness", null) }, { openForm("fitness", it) }, { deleteId = it }, state.busy, { openForm("practice", null) }, { openForm("practice", it) }, { openForm("testday", null) })
                                Tab.BODY -> BodyHistory(records.body, records.profile.metric, { openForm("body", null) }, { openForm("body", it) }, { deleteId = it }, state.busy)
                                Tab.RUCK -> TrainingScreen(records, state.data.activeRuck, state.busy, vm::deleteRuck, vm::saveWorkout, vm::report, notificationRequest, manualWorkoutKind, manualWorkoutMeters, manualWorkoutSeconds,
                                    vm.table.resultForPoints(Event.RUN, records.personal.eventGoal, records.profile.age, if (records.training.course.combatAft) Standard.COMBAT else records.profile.standard))
                                Tab.MANUAL -> manualState.SaveableStateProvider("manual") {
                                    FieldManualScreen(records, state.busy, vm::manual,
                                        { event -> manualPracticeEvent = event; tab = Tab.FITNESS; fitnessView = FitnessView.PRACTICE; openForm("practice", null) },
                                        { kind, plan ->
                                            manualWorkoutKind = kind; manualWorkoutMeters = plan?.meters; manualWorkoutSeconds = plan?.seconds?.roundToInt()
                                            tab = Tab.RUCK
                                        }, vm::wocs, vm::personal, manualGuide, { manualGuide = null }, workoutActive)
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
    val newBadges = AchievementEngine.unseen(records, badges)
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
