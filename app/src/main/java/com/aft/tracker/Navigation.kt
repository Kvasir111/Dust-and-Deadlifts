package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class Tab(val title: String, val icon: Int, val selectedIcon: Int) {
    OVERVIEW("Overview", AppIcons.Dashboard, AppIcons.DashboardFilled), FITNESS("AFT", AppIcons.FitnessCenter, AppIcons.FitnessCenterFilled),
    BODY("Body", AppIcons.Straighten, AppIcons.StraightenFilled), RUCK("Track", AppIcons.Hiking, AppIcons.HikingFilled), MANUAL("Manual", AppIcons.MenuBook, AppIcons.MenuBookFilled)
}

@Composable
internal fun NavigationItems(selectedTab: Tab, expanded: Boolean, select: (Tab) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Tab.entries.forEach { item ->
            WideNavigationRailItem(modifier = Modifier.testTag("navigation.${item.name}"), selected = selectedTab == item, onClick = { select(item) }, railExpanded = expanded,
                icon = { AppIcon(if (selectedTab == item) item.selectedIcon else item.icon, null) },
                label = { Text(item.title, fontWeight = if (selectedTab == item) FontWeight.Bold else FontWeight.Medium) })
        }
    }
}

@Composable
internal fun BottomNavigation(selectedTab: Tab, select: (Tab) -> Unit) {
    ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { item ->
            ShortNavigationBarItem(modifier = Modifier.testTag("navigation.${item.name}"), selected = selectedTab == item, onClick = { select(item) },
                icon = { AppIcon(if (selectedTab == item) item.selectedIcon else item.icon, null) },
                label = { Text(item.title, fontWeight = if (selectedTab == item) FontWeight.Bold else FontWeight.Medium) })
        }
    }
}
