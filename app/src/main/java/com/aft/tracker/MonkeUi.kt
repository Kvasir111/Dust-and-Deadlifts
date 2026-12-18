package com.aft.tracker

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class MonkeSection(val label: String, val title: String, val subtitle: String, @param:DrawableRes val art: Int) {
    OVERVIEW("OVERVIEW", "Monke Evolution", "A little stronger. A little faster. Every entry counts.", R.drawable.mascot_overview),
    AFT("ARMY FITNESS TEST", "Primate Performance", "Five events. One stronger monke. Keep every result.", R.drawable.mascot_strength),
    BODY("BODY COMPOSITION", "Know Your Monke", "Measurements, not guesswork. See how you change.", R.drawable.mascot_body),
    RUCK("RUCK TRACKER", "Ruck & Roll", "Pack on. Head up. One step at a time.", R.drawable.mascot_ruck),
    RUN("4-MILE RUN", "Monke in Motion", "Four miles. One continuous clock.", R.drawable.mascot_run),
    SETTINGS("SETTINGS", "Base Camp", "Your units. Your targets. Your kind of monke.", R.drawable.mascot_settings),
    LIBRARY("TRAINING LIBRARY", "Monke Field Manual", "Choose your next training block.", R.drawable.mascot_strength),
    ACHIEVEMENTS("ACHIEVEMENTS", "Primate Honors", "Small wins for the troop. Milestones that last.", R.drawable.mascot_achievements)
}

/** Illustrations support the headings; native labels and controls carry the meaning. */
@Composable
internal fun MonkeArt(@DrawableRes art: Int = R.drawable.ic_launcher_mascot, size: Dp = 88.dp) {
    Image(painterResource(art), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(size))
}

@Composable
internal fun MonkeBanner(section: MonkeSection, compact: Boolean = false) {
    val shortWindow = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 500.dp
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
        if (compact || shortWindow || LocalDensity.current.fontScale > 1.3f) Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            MonkeArt(section.art, 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(section.label, style = MaterialTheme.typography.labelSmall)
                Text(section.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            }
        } else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 420.dp || LocalDensity.current.fontScale > 1.25f
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            MonkeArt(section.art, 64.dp)
                            Text(section.label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        }
                        MonkeTitle(section.title)
                    }
                } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(section.label, style = MaterialTheme.typography.labelSmall)
                        MonkeTitle(section.title)
                    }
                    MonkeArt(section.art, 88.dp)
                }
            }
            Text(section.subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MonkeTitle(title: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun MonkeEmpty(title: String, message: String) {
    Panel(title) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
