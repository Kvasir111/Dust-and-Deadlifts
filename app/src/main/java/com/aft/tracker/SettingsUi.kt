package com.aft.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal enum class SettingsPage(val title: String, val summary: String, val icon: Int) {
    PROFILE("Profile & units", "Test age, AFT standard, units and date format", AppIcons.Person),
    APPEARANCE("Appearance & celebrations", "Theme and achievement celebrations", AppIcons.Palette),
    GOALS("Requirements & goals", "Course targets and personal goals", AppIcons.Flag),
    TRACKING("Workout audio", "Split announcements and voice test", AppIcons.VolumeUp),
    DATA("Data & backups", "Automatic backup, export and restore", AppIcons.Save),
    UPDATES("App updates", "Check for releases and manage alerts", AppIcons.SystemUpdate),
    ABOUT("About & scoring", "Scoring rules, privacy and official sources", AppIcons.Info)
}

@Composable
internal fun Settings(profile: Profile, busy: Boolean, save: (Profile) -> Unit, appearance: (AppearanceMode) -> Unit, export: () -> Unit, restore: () -> Unit, training: TrainingPreferences, saveTraining: (TrainingPreferences) -> Unit, csv: () -> Unit, celebrations: Boolean, saveCelebrations: (Boolean) -> Unit, destination: SettingsPage?, navigate: (SettingsPage?) -> Unit, recoveryAvailable: Boolean = false, recover: () -> Unit = {}, personal: PersonalTools = PersonalTools(), updatePersonal: (PersonalChange) -> Unit = {}, backupData: AppData, report: (String) -> Unit = {}) {
    var age by rememberSaveable(profile.age) { mutableStateOf(profile.age.toString()) }
    var standard by rememberSaveable(profile.standard) { mutableStateOf(profile.standard) }
    var metric by rememberSaveable(profile.metric) { mutableStateOf(profile.metric) }
    var dateStyle by rememberSaveable(profile.dateStyle) { mutableStateOf(profile.dateStyle) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val ageNumber = age.toIntOrNull()?.takeIf { it in 17..120 }
    val uri = LocalUriHandler.current
    BackHandler(destination != null) { if (!busy) navigate(null) }

    Page(scrollKey = destination) {
        val page = destination
        if (page == null) {
            MonkeBanner(MonkeSection.SETTINGS, compact = LocalDensity.current.fontScale > 1.25f)
            SettingsGroup("Training", listOf(SettingsPage.PROFILE, SettingsPage.GOALS, SettingsPage.TRACKING), busy, navigate)
            SettingsGroup("Your app", listOf(SettingsPage.APPEARANCE, SettingsPage.UPDATES), busy, navigate)
            SettingsGroup("Data & information", listOf(SettingsPage.DATA, SettingsPage.ABOUT), busy, navigate)
            Text("Dust & Deadlifts · ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(page.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            when (page) {
                SettingsPage.PROFILE -> {
                    Text("Defaults for new entries. Saved tests keep their own age and standard.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Input("Default test age", age, { age = it }, if (submitted && ageNumber == null) "Enter an age from 17 to 120" else null, keyboard = KeyboardType.Number, enabled = !busy)
                    StandardPicker(standard, { standard = it }, !busy)
                    LabeledSwitch("Metric body measurements", if (metric) "Centimeters and kilograms" else "Inches and pounds", metric, { metric = it }, !busy)
                    Text("Deadlift results always use pounds.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DateStylePicker(dateStyle, { dateStyle = it }, !busy)
                    PrimaryButton(onClick = { submitted = true; if (ageNumber != null) save(profile.copy(age = ageNumber, standard = standard, metric = metric, dateStyle = dateStyle)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save profile") }
                }
                SettingsPage.APPEARANCE -> {
                    Panel("THEME") {
                        Column(Modifier.selectableGroup()) {
                            AppearanceMode.entries.forEach { mode ->
                                Surface(onClick = { appearance(mode) }, enabled = !busy, color = Color.Transparent,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { selected = profile.appearance == mode; role = Role.RadioButton }) {
                                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        RadioButton(selected = profile.appearance == mode, onClick = null, enabled = !busy)
                                        Column(Modifier.weight(1f)) {
                                            Text(mode.label, fontWeight = FontWeight.SemiBold)
                                            Text(mode.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Panel("ACHIEVEMENTS") {
                        LabeledSwitch("Achievement celebrations", "Show new-badge celebrations. Progress is always tracked.", celebrations, saveCelebrations, !busy)
                    }
                    Text("Changes save immediately.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SettingsPage.GOALS -> { TargetDatesSettings(personal, busy, updatePersonal); TrainingSettings(training, profile.metric, busy, saveTraining) }
                SettingsPage.TRACKING -> TrackingSettings(training, busy, saveTraining)
                SettingsPage.DATA -> {
                    BackupPanel(backupData, busy, export, report)
                    Panel("RESTORE & SPREADSHEETS") {
                        SecondaryButton(onClick = restore, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Restore JSON backup") }
                        if (recoveryAvailable) {
                            SecondaryButton(onClick = recover, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("backup.recovery")) { Text("Go back to before last import") }
                            Text("Opens the safety copy made just before your last import. You see a preview first. Replacing removes anything added since.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SecondaryButton(onClick = csv, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Export CSV history") }
                        Text("Restoring replaces current records after confirmation. CSV is for spreadsheets and cannot be restored. Uninstalling deletes local records. Exported files contain personal measurements in plain text.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BackupSettings(training, busy, saveTraining)
                }
                SettingsPage.UPDATES -> UpdateSettings()
                SettingsPage.ABOUT -> {
                    Panel("SCORING") {
                        Text("AFT tables: June 1, 2025. General requires 300 total; Combat requires 350 using M | C columns. Both require at least 60 per event.")
                        Text("WHtR: Army Directive 2026-13; threshold below 0.55. Standard five-event AFT only; medical exemptions and profile-specific requirements are not assessed.")
                        TextButton(onClick = { uri.openUri("https://www.army.mil/aft/") }) { Text("Army AFT guidance") }
                        TextButton(onClick = { uri.openUri("https://www.army.mil/tellyourformation/index.html") }) { Text("Army body composition guidance") }
                    }
                    Details("Open-source icons") {
                        Text("Material Symbols by Google · Apache License 2.0. The full license is bundled with the app and included in the repository.")
                        TextButton(onClick = { uri.openUri("https://github.com/google/material-design-icons/blob/master/LICENSE") }) { Text("Read the icon license") }
                    }
                    Panel("PRIVACY") {
                        Text("Records stay in private app storage. No account or analytics. Optional GitHub update checks use the network; the app never uploads fitness records itself. Automatic backups go only to the file or folder you choose, through that storage app. GitHub receives normal connection information, including your IP address. Training resource links open external websites in your browser; no fitness records are attached.")
                        Text("Android automatic backup is disabled. Use Data & backups to keep your own copy.")
                    }
                    Text("Dust & Deadlifts · ${BuildConfig.VERSION_NAME} · Independent personal tracker", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, items: List<SettingsPage>, busy: Boolean, navigate: (SettingsPage?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp).semantics { heading() })
        Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            items.forEach { item ->
                Surface(onClick = { navigate(item) }, enabled = !busy, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            AppIcon(item.icon, null, Modifier.padding(8.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(item.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AppIcon(AppIcons.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
