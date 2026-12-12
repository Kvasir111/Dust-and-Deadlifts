package com.aft.tracker

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ColumnScope.WocsSopShelf() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var pending by rememberSaveable { mutableStateOf<WocsSop?>(null) }
    var reading by rememberSaveable { mutableStateOf<WocsSop?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val selected = pending
        pending = null
        if (uri != null && selected != null) scope.launch {
            busy = true
            message = null
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use {
                        WocsSopFiles.import(context, selected, it)
                    }
                }
                revision++
                message = "${selected.title} saved for offline reading."
            } catch (e: CancellationException) { throw e
            } catch (_: Exception) { message = "Could not import this PDF. Choose an unencrypted PDF under 30 MB. Any previous copy is unchanged." }
            finally { busy = false }
        }
    }
    Text("Your offline references", style = MaterialTheme.typography.titleLarge)
    Text("Import your course copies once, then read them without a connection.", style = MaterialTheme.typography.bodyMedium)
    WocsSop.entries.forEach { sop ->
        val available = remember(sop, revision) { sop.file(context).isFile }
        Panel(sop.title) {
            Text(sop.description)
            Text(if (available) "Saved on this device" else "No PDF imported", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (available) PrimaryButton(onClick = { reading = sop }, enabled = !busy,
                modifier = Modifier.testTag("sop.read.${sop.name}")) { Text("Read ${sop.title}") }
            TextButton(onClick = { pending = sop; picker.launch(arrayOf("application/pdf")) }, enabled = !busy,
                modifier = Modifier.testTag("sop.import.${sop.name}")) { Text(if (available) "Replace PDF" else "Import ${sop.title}") }
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    message?.let { Text(it, modifier = Modifier.testTag("sop.message")) }
    Text("Personal copies stay on this device and are separate from fitness backups. Use your current class guidance; imported documents are not checked for updates.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    reading?.let { sop -> key(sop) { WocsSopReader(sop) { reading = null } } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WocsSopReader(sop: WocsSop, close: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val file = remember(sop) { sop.file(context) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var jump by rememberSaveable { mutableStateOf("") }
    var zoom by rememberSaveable { mutableStateOf(false) }
    var tools by rememberSaveable { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(file, page) {
        loading = true
        bitmap = null
        error = null
        try {
            count = withContext(Dispatchers.IO) { WocsSopFiles.pages(file) }
            bitmap = withContext(Dispatchers.IO) { WocsSopFiles.render(file, page.coerceIn(0, count - 1)) }
        } catch (e: CancellationException) { throw e
        } catch (_: Exception) { error = "Could not read this page. Try opening the PDF in another app or import it again." }
        finally { loading = false }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Scroll controls separately so large text still leaves room for the document.
                Column(Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = close, modifier = Modifier.testTag("sop.close")) { Text("Back to SOPs") }
                    Text(sop.title, style = MaterialTheme.typography.headlineSmall)
                    Text(if (count > 0) "PDF page ${page + 1} of $count" else "Opening PDF…", modifier = Modifier.testTag("sop.page"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { page--; jump = "" }, enabled = page > 0 && !loading,
                            modifier = Modifier.testTag("sop.previous")) { Text("Previous page") }
                        OutlinedButton(onClick = { page++; jump = "" }, enabled = page < count - 1 && !loading,
                            modifier = Modifier.testTag("sop.next")) { Text("Next page") }
                        FilterChip(zoom, { zoom = !zoom }, label = { Text("2× zoom") }, modifier = Modifier.testTag("sop.zoom"))
                    }
                    TextButton(onClick = { tools = !tools }, modifier = Modifier.testTag("sop.tools")) {
                        Text(if (tools) "Hide reader tools" else "Page jump & PDF app")
                    }
                    if (tools) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(jump, { if (it.length <= 4 && it.all(Char::isDigit)) jump = it },
                                label = { Text("PDF page") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("sop.jump"))
                            TextButton(onClick = { page = jump.toInt() - 1; jump = ""; focus.clearFocus(); keyboard?.hide() }, enabled = !loading && (jump.toIntOrNull() ?: 0) in 1..count,
                                modifier = Modifier.testTag("sop.go")) { Text("Go") }
                        }
                        TextButton(onClick = {
                            try {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.sops", file)
                                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            } catch (_: ActivityNotFoundException) { error = "No PDF app installed. You can still read pages here." }
                        }) { Text("Open in PDF app") }
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val width = maxWidth * if (zoom) 2f else 1f
                    key(page, zoom) {
                        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())) {
                            bitmap?.let { image ->
                                Image(image.asImageBitmap(), "${sop.title}, PDF page ${page + 1}. For selectable text and screen reader support, open in a PDF app.",
                                    modifier = Modifier.requiredWidth(width).height(width * image.height / image.width).testTag("sop.image"))
                            }
                        }
                    }
                }
            }
        }
    }
}
