package com.aft.tracker

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Display only: records, backups and CSV always keep ISO dates. Names are stored in backups. */
enum class DateStyle(val label: String, pattern: String) {
    ISO("YYYY-MM-DD", "uuuu-MM-dd"), MDY("MM/DD/YYYY", "MM/dd/uuuu"), DMY("DD/MM/YYYY", "dd/MM/uuuu"),
    MDY_SHORT("MM/DD/YY", "MM/dd/uu"), DMY_SHORT("DD/MM/YY", "dd/MM/uu"), MILITARY("DD MMM YYYY", "dd MMM uuuu");

    private val formatter = DateTimeFormatter.ofPattern(pattern, Locale.US)
    fun format(date: LocalDate): String = date.format(formatter).let { if (this == MILITARY) it.uppercase(Locale.US) else it }
    fun format(iso: String): String = runCatching { format(LocalDate.parse(iso)) }.getOrDefault(iso)
}

internal val LocalDateStyle = staticCompositionLocalOf { DateStyle.ISO }

@Composable internal fun shownDate(iso: String): String = LocalDateStyle.current.format(iso)
@Composable internal fun shownDate(timestamp: Long): String = shownDate(trendDate(timestamp))
@Composable internal fun shownDateTime(timestamp: Long): String = "${shownDate(timestamp)} · " +
    remember(timestamp) { DateTimeFormatter.ofPattern("HH:mm", Locale.US).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(timestamp)) }

/** A date is picked, never parsed from ambiguous text. The picker also accepts keyboard entry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateInput(label: String, iso: String, change: (String) -> Unit, error: String? = null, enabled: Boolean = true,
    allowFuture: Boolean = false, tag: String = "input.$label") {
    var picking by rememberSaveable { mutableStateOf(false) }
    val presses = remember { MutableInteractionSource() }
    LaunchedEffect(presses, enabled) { presses.interactions.collect { if (enabled && it is PressInteraction.Release) picking = true } }
    OutlinedTextField(value = shownDate(iso), onValueChange = {}, readOnly = true, singleLine = true, enabled = enabled, label = { Text(label) },
        isError = error != null, supportingText = error?.let { { Text(it) } }, interactionSource = presses,
        trailingIcon = { IconButton(onClick = { picking = true }, enabled = enabled) { AppIcon(AppIcons.CalendarMonth, "Choose ${label.lowercase(Locale.US)}") } },
        modifier = Modifier.fillMaxWidth().testTag(tag).semantics { onClick("Choose date") { if (enabled) picking = true; enabled } })
    if (picking) {
        val today = remember { LocalDate.now() }
        val initial = runCatching { LocalDate.parse(iso) }.getOrNull()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            initialDisplayedMonthMillis = (initial ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = 1970..if (allowFuture) today.year + 30 else today.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = allowFuture || !pickedDate(utcTimeMillis).isAfter(today)
                override fun isSelectableYear(year: Int) = allowFuture || year <= today.year
            })
        DatePickerDialog(onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { change(pickedDate(it).toString()) }; picking = false },
                enabled = state.selectedDateMillis != null) { Text("Use date") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
}

internal fun pickedDate(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
internal fun DateStylePicker(style: DateStyle, change: (DateStyle) -> Unit, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    Column {
        Text("Date format", style = MaterialTheme.typography.titleSmall)
        Box {
            SecondaryButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("profile.dateStyle")) {
                Text("${style.format(today)} · ${style.label}", Modifier.weight(1f)); AppIcon(AppIcons.ArrowDropDown, null)
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                DateStyle.entries.forEach { choice -> DropdownMenuItem(text = { Text("${choice.format(today)} · ${choice.label}") }, onClick = { change(choice); expanded = false }) }
            }
        }
    }
}
