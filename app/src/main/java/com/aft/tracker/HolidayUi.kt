package com.aft.tracker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

internal val LocalHoliday = staticCompositionLocalOf<Holiday?> { null }

/** Re-evaluate at local midnight, on resume, and after date/time/time-zone changes. */
@Composable
internal fun rememberLocalDate(): LocalDate {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var date by remember { mutableStateOf(LocalDate.now()) }
    var clockRevision by remember { mutableLongStateOf(0L) }
    DisposableEffect(context, owner) {
        fun refresh() { date = LocalDate.now(); clockRevision++ }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(observer)
        onDispose { context.unregisterReceiver(receiver); owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(clockRevision) {
        while (true) {
            val now = ZonedDateTime.now()
            date = now.toLocalDate()
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            delay(Duration.between(now, midnight).toMillis().coerceAtLeast(1L))
        }
    }
    return date
}

@Composable
internal fun HolidayGreeting() {
    val holiday = LocalHoliday.current ?: return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = when (holiday) {
                Holiday.CHRISTMAS -> AppIcons.Park
                Holiday.NEW_YEAR -> AppIcons.Celebration
                Holiday.HALLOWEEN -> AppIcons.Nightlight
                Holiday.EASTER -> AppIcons.Egg
                Holiday.ST_PATRICK -> AppIcons.LocalFlorist
                Holiday.INDEPENDENCE -> AppIcons.Flag
                Holiday.VETERANS -> AppIcons.MilitaryTech
                Holiday.THANKSGIVING -> AppIcons.Restaurant
            }
            AppIcon(icon, null, Modifier.size(32.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(holiday.title, style = MaterialTheme.typography.titleLarge)
                Text(holiday.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
