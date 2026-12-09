package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AchievementsScreen(badges: List<BadgeProgress>) {
    var category by rememberSaveable { mutableStateOf<BadgeCategory?>(null) }
    var unlockedOnly by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    Page(category to unlockedOnly) {
        MonkeBanner(MonkeSection.ACHIEVEMENTS, compact = true)
        Panel("YOUR BADGE COLLECTION", featured = true) {
            Metric("${badges.count { it.earned }} / ${badges.size}", "achievements unlocked")
            LinearProgressIndicator(progress = { badges.count { it.earned }.toFloat() / badges.size.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { help = true }) { Text("How badges work") }
        }
        badges.filterNot { it.earned }.maxByOrNull { it.fraction }?.let { next ->
            Panel("NEXT EVOLUTION") {
                Text(next.definition.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(next.definition.description)
                Text(next.progress, color = MaterialTheme.colorScheme.primary)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = category == null, onClick = { category = null }, label = { Text("All badges") })
            BadgeCategory.entries.forEach { item -> FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item.label) }) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Unlocked only", modifier = Modifier.weight(1f))
            Switch(checked = unlockedOnly, onCheckedChange = { unlockedOnly = it }, modifier = Modifier.semantics { contentDescription = "Unlocked only" })
        }
        val filtered = badges.filter { (category == null || it.definition.category == category) && (!unlockedOnly || it.earned) }
        if (filtered.isEmpty()) Text("No unlocked badges in this category yet. Turn off Unlocked only to see what is ahead.")
        filtered.groupBy { it.definition.category }.forEach { (group, items) ->
            Text(group.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            items.forEach { badge -> BadgeCard(badge) }
        }
    }
    if (help) AlertDialog(onDismissRequest = { help = false }, title = { Text("Every badge has a story") }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Badges are calculated from saved records on this device. Each card shows its exact criteria and the earliest qualifying date in your history.")
            Text("Practice, record events, and manual entries count. Timed badges require completed, uninterrupted events; timed rucks also require a known load and a continuous clock. Legacy GPS rucks with unknown timing cannot earn timed badges.")
            Text("Correcting or deleting a result can change your badges and earned dates. Each badge celebrates once; importing existing history quietly fills your collection. Celebrations wait until your active workout ends.")
            Text("Time and load badges use fixed milestones so they remain comparable after WOCS. Beat the Brief uses the personal goal saved with that run. Badges are personal milestones, not official certification.")
        }
    }, confirmButton = { TextButton(onClick = { help = false }) { Text("Got it") } })
}

@Composable
private fun BadgeCard(badge: BadgeProgress) {
    Panel(if (badge.earned) "UNLOCKED · ${badge.earnedOn}" else "IN PROGRESS") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Icon(if (badge.earned) Icons.Outlined.CheckCircle else Icons.Outlined.Lock, null,
                tint = if (badge.earned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(badge.definition.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        }
        if (badge.earned) Text(badge.evidence, style = MaterialTheme.typography.bodyMedium)
        else {
            LinearProgressIndicator(progress = { badge.fraction.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text(badge.progress, style = MaterialTheme.typography.bodyMedium)
        }
        Details("Criteria & details", badge.definition.title) {
            Text(badge.definition.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun AchievementCelebration(badges: List<BadgeProgress>, busy: Boolean, acknowledge: () -> Unit, view: () -> Unit) {
    AlertDialog(onDismissRequest = { if (!busy) acknowledge() }, icon = { MonkeArt(R.drawable.mascot_achievements, 88.dp) },
        title = { Text("Monke leveled up!") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (badges.size == 1) "Achievement unlocked" else "${badges.size} achievements unlocked", style = MaterialTheme.typography.titleMedium)
                badges.forEach { badge ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(badge.definition.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(badge.definition.description)
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = view, enabled = !busy) { Text("View badges") } },
        dismissButton = { TextButton(onClick = acknowledge, enabled = !busy) { Text("Keep going") } })
}
