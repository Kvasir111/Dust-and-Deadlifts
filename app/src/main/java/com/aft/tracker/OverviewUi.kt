package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun Overview(data: AppData, table: ScoreTable, badges: List<BadgeProgress>, achievements: () -> Unit, newFitness: () -> Unit, newBody: () -> Unit, export: () -> Unit, busy: Boolean, saveTraining: (TrainingPreferences) -> Unit, requirements: () -> Unit, trainingLibrary: () -> Unit, updatePersonal: (PersonalChange) -> Unit, practice: (Event) -> Unit, guide: (String) -> Unit) = Page {
    MonkeBanner(MonkeSection.OVERVIEW, compact = true)
    HolidayGreeting()
    UpdateBanner()
    OverviewEntryActions(newFitness, newBody, busy)
    ReadinessPanel(data, table, busy, saveTraining, requirements)
    TargetCountdown(data.personal, busy, updatePersonal)
    AftFocusPanel(data, table, updatePersonal, practice, guide)
    val fitness = remember(data.fitness) { data.fitness.latestFirst() }
    val body = remember(data.body) { data.body.latestBodyFirst() }
    Panel("LATEST ARMY FITNESS TEST", featured = true) {
        fitness.firstOrNull()?.let { r ->
            Metric("${table.scores(r).sum()} / 500", "${shownDate(r.date)} · ${r.standard.label} · age ${r.age}")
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
            Metric(r.ratioText, "Waist-to-height ratio · ${shownDate(r.date)}")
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
internal fun OverviewEntryActions(fitness: () -> Unit, body: () -> Unit, busy: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton(onClick = fitness, enabled = !busy) { AppIcon(AppIcons.Add, null); Spacer(Modifier.width(8.dp)); Text("Log an AFT") }
        SecondaryButton(onClick = body, enabled = !busy, modifier = Modifier.align(Alignment.CenterVertically)) { Text("Log measurements") }
    }
}
