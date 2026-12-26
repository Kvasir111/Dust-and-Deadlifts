package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import java.time.LocalDate

@Composable
internal fun BodyHistory(records: List<BodyRecord>, metric: Boolean, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit, busy: Boolean) {
    val ordered = remember(records) { records.latestBodyFirst() }
    LazyPage {
        section("header") {
            MonkeBanner(MonkeSection.BODY, compact = true)
            PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log measurements") }
            if (ordered.isEmpty()) MonkeEmpty("Meet your baseline", "First, get to know your monke. Log measurements to start your personal trend.")
        }
        items(ordered, key = { it.id }, contentType = { "body" }) { BodyCard(it, metric, busy, edit, delete) }
        section("about") {
            Details("How waist-to-height ratio works") {
                Text("Waist ÷ height, using the same unit. The threshold is less than 0.55; feedback uses the unrounded ratio.")
                Text("Body fat percentage is a separate, optional measured value. Follow official measurement and recording procedures for assessments.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun BodyCard(r: BodyRecord, metric: Boolean, busy: Boolean, edit: (String) -> Unit, delete: (String) -> Unit) = Panel(shownDate(r.date)) {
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

internal fun preciseMeasurement(value: Double, factor: Double) = java.math.BigDecimal.valueOf(value).multiply(java.math.BigDecimal.valueOf(factor)).stripTrailingZeros().toPlainString()

@Composable
internal fun BodyForm(profile: Profile, existing: BodyRecord?, busy: Boolean, save: (BodyRecord) -> Unit, dirtyChanged: (Boolean) -> Unit) {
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
        DateInput("Measurement date", date, { date = it }, if (submitted && !validDate(date)) "Choose a date no later than today" else null, enabled = !busy)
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
