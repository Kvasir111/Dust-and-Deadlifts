package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
internal fun Page(scrollKey: Any? = Unit, content: @Composable ColumnScope.() -> Unit) {
    val scroll = key(scrollKey) { rememberScrollState() }
    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

/** Same column as [Page], but off-screen records are not composed. Use for growing histories. */
@Composable
internal fun LazyPage(scrollKey: Any? = Unit, content: LazyListScope.() -> Unit) {
    val state = key(scrollKey) { rememberLazyListState() }
    LazyColumn(Modifier.widthIn(max = 680.dp).fillMaxSize().testTag("page.list"), state, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}
/** Non-record content above or below a history. */
internal fun LazyListScope.section(key: String, content: @Composable ColumnScope.() -> Unit) = item(key = key, contentType = key) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

/** Shrinks only when enlarged text would otherwise split the longest word across lines. */
@Composable
internal fun WholeWordText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        // Android scales large text non-linearly, so measure each smaller size instead of computing one.
        val fitted = remember(text, style, measurer, width) {
            generateSequence(style) { it.copy(fontSize = it.fontSize * .95f, lineHeight = it.lineHeight * .95f) }.take(16).let { sizes ->
                sizes.firstOrNull { size -> text.split(' ').all { measurer.measure(it, size, softWrap = false, maxLines = 1).size.width < width } } ?: sizes.last()
            }
        }
        Text(text, style = fitted)
    }
}

@Composable
internal fun Heading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WholeWordText(title, MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), Modifier.semantics { heading() })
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
internal fun RecordActions(edit: () -> Unit, delete: () -> Unit, busy: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryButton(onClick = edit, enabled = !busy) { Text("Edit") }
        TextButton(onClick = delete, enabled = !busy) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    }
}

internal fun decimal(value: Double, places: Int = 1) = String.format(Locale.US, "%.${places}f", value)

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
internal fun NotesInput(value: String, change: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(value = value, onValueChange = { if (it.length <= 2000) change(it) }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, enabled = enabled)
}
