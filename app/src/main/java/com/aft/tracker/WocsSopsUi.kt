package com.aft.tracker

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers.Default
import kotlinx.coroutines.withContext

@Composable
internal fun ColumnScope.WocsSopShelf(progress: WocsProgress, update: (WocsChange) -> Unit, personal: PersonalTools, updatePersonal: (PersonalChange) -> Unit) {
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
    Text("PDFs stay on this device. Page bookmarks and reading position are included in JSON backups; reimport the same PDF to use them. A different PDF starts fresh page markers.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    reading?.let { sop -> key(sop) { WocsSopReader(sop, progress, update, personal, updatePersonal) { reading = null } } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WocsSopReader(sop: WocsSop, progress: WocsProgress, update: (WocsChange) -> Unit, personal: PersonalTools, updatePersonal: (PersonalChange) -> Unit, initialPage: Int? = null, close: () -> Unit) {
    val context = LocalContext.current
    val file = remember(sop) { sop.file(context) }
    var page by rememberSaveable { mutableIntStateOf(initialPage ?: -1) }
    var addStudyCard by rememberSaveable { mutableStateOf(false) }
    var addPageNote by rememberSaveable { mutableStateOf(false) }
    var showPageNotes by rememberSaveable { mutableStateOf(false) }
    var editNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var fingerprint by remember { mutableStateOf<String?>(null) }
    var jump by rememberSaveable { mutableStateOf("") }
    var zoom by rememberSaveable { mutableStateOf(false) }
    var tools by rememberSaveable { mutableStateOf(false) }
    var showJump by rememberSaveable { mutableStateOf(false) }
    var textMode by rememberSaveable { mutableStateOf(WocsPdfText.supported() && context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var highlight by rememberSaveable { mutableStateOf("") }
    var textPages by remember { mutableStateOf<List<String>?>(null) }
    var textLoading by remember { mutableStateOf(false) }
    var textDone by remember { mutableIntStateOf(0) }
    var textError by remember { mutableStateOf<String?>(null) }
    var textRetry by remember { mutableIntStateOf(0) }
    var searchResults by remember { mutableStateOf(PdfTextResults(emptyList(), false)) }
    var searchJump by remember { mutableStateOf<PdfTextHit?>(null) }
    val needText = textMode || showSearch
    var showBookmarks by rememberSaveable { mutableStateOf(false) }
    var editBookmark by rememberSaveable { mutableStateOf(false) }
    var label by rememberSaveable { mutableStateOf("") }
    var count by remember { mutableIntStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    val bookmarks = fingerprint?.let { progress.document(sop, it).bookmarks }.orEmpty()
    LaunchedEffect(file) {
        try {
            val info = withContext(Dispatchers.IO) { WocsSopFiles.pages(file) to WocsSopFiles.fingerprint(file) }
            count = info.first
            fingerprint = info.second
            page = (if (page < 0) progress.document(sop, info.second).page else page).coerceIn(0, count - 1)
        } catch (e: CancellationException) { throw e
        } catch (_: Exception) { loading = false; error = "Could not open this PDF. Import it again." }
    }
    LaunchedEffect(needText, fingerprint, textRetry) {
        if (!needText || fingerprint == null || textPages != null || Build.VERSION.SDK_INT < 35) return@LaunchedEffect
        textLoading = true; textError = null; textDone = 0
        try {
            textPages = WocsPdfText.extract(file) { textDone = it }
        } catch (e: CancellationException) { throw e
        } catch (_: Exception) { textError = "Could not extract this document's text. You can still use original pages or open it in a PDF app." }
        finally { textLoading = false }
    }
    LaunchedEffect(searchQuery, textPages) {
        searchResults = PdfTextResults(emptyList(), false)
        delay(300)
        val pages = textPages ?: return@LaunchedEffect
        searchResults = withContext(Default) { WocsPdfText.search(pages, searchQuery) }
    }
    LaunchedEffect(page, fingerprint, textMode) {
        val identity = fingerprint ?: return@LaunchedEffect
        if (page < 0) return@LaunchedEffect
        if (textMode) {
            loading = false; bitmap = null
            val position = page
            update { it.page(sop, identity, position) }
            return@LaunchedEffect
        }
        loading = true
        bitmap = null
        error = null
        try {
            bitmap = withContext(Dispatchers.IO) { WocsSopFiles.render(file, page) }
            val position = page
            update { it.page(sop, identity, position) }
        } catch (e: CancellationException) { throw e
        } catch (_: Exception) { error = "Could not read this page. Try opening the PDF in another app or import it again." }
        finally { loading = false }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding().testTag("sop.reader")) {
            Column(Modifier.fillMaxSize()) {
                Text(sop.title, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("sop.document")) {
                    if (textMode) {
                        key(page) {
                            val scroll = rememberScrollState()
                            val pending = searchJump?.takeIf { it.page == page }
                            var targetY by remember(pending) { mutableIntStateOf(-1) }
                            LaunchedEffect(targetY) { if (targetY >= 0) { scroll.scrollTo(targetY); searchJump = null } }
                            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Text view · PDF page ${page + 1}", style = MaterialTheme.typography.labelLarge)
                                if (textLoading) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                    Text("Reading document text: $textDone of $count pages")
                                } else if (textError != null) {
                                    Text(textError!!)
                                    TextButton(onClick = { textRetry++ }) { Text("Retry text extraction") }
                                } else {
                                    val text = textPages?.getOrNull(page).orEmpty()
                                    if (text.isBlank()) Text("No embedded text on this page. Switch to original pages to view images; scanned pages need OCR in another app.", modifier = Modifier.testTag("sop.text.empty"))
                                    else SelectionContainer {
                                        val matches = remember(text, highlight) { WocsPdfText.search(listOf(text), highlight).hits }
                                        val annotated = buildAnnotatedString {
                                            append(text)
                                            matches.forEach { hit -> addStyle(SpanStyle(background = MaterialTheme.colorScheme.secondaryContainer,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer), hit.offset, hit.offset + hit.length) }
                                        }
                                        Text(annotated, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("sop.text"),
                                            onTextLayout = { layout -> pending?.let { hit ->
                                                targetY = layout.getBoundingBox(hit.offset.coerceIn(0, text.lastIndex)).top.toInt()
                                            } })
                                    }
                                }
                            }
                        }
                    } else {
                        val width = maxWidth * if (zoom) 2f else 1f
                        key(page, zoom) {
                            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())) {
                                bitmap?.let { image ->
                                    Image(image.asImageBitmap(), "${sop.title}, PDF page ${page + 1}. " + if (WocsPdfText.supported())
                                        "Use Text view in More for selectable text and screen reader support." else "For selectable text and screen reader support, open in a PDF app.",
                                        modifier = Modifier.requiredWidth(width).height(width * image.height / image.width).testTag("sop.image"))
                                }
                            }
                        }
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().testTag("sop.navigation")) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton(onClick = { page--; jump = "" }, enabled = page > 0 && !loading,
                                modifier = Modifier.size(48.dp).testTag("sop.previous")) { AppIcon(AppIcons.ArrowBack, "Previous page") }
                            TextButton(onClick = { jump = (page + 1).toString(); showJump = true }, enabled = !loading && page >= 0,
                                modifier = Modifier.weight(1f).testTag("sop.page")) {
                                Text(if (count > 0 && page >= 0) "PDF page ${page + 1} of $count" else "Opening PDF…")
                            }
                            FilledTonalIconButton(onClick = { page++; jump = "" }, enabled = page >= 0 && page < count - 1 && !loading,
                                modifier = Modifier.size(48.dp).testTag("sop.next")) { AppIcon(AppIcons.ArrowForward, "Next page") }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ReaderAction("Done", "Back to SOPs", AppIcons.Close, "sop.close", Modifier.weight(1f), onClick = close)
                            val saved = bookmarks.any { it.page == page }
                            ReaderAction(if (saved) "Edit" else "Save", if (saved) "Edit page bookmark" else "Bookmark page", AppIcons.Flag,
                                "sop.bookmark", Modifier.weight(1f), highlighted = saved,
                                enabled = !loading && fingerprint != null && (bookmarks.size < 100 || saved)) {
                                label = bookmarks.find { it.page == page }?.label ?: "Page ${page + 1}"
                                editBookmark = true
                            }
                            ReaderAction("List", "Saved pages (${bookmarks.size})", AppIcons.MenuBook, "sop.bookmarks", Modifier.weight(1f),
                                enabled = bookmarks.isNotEmpty()) { showBookmarks = true }
                            ReaderAction("Zoom", if (zoom) "Return to page width" else "Zoom to 2×", null, "sop.zoom",
                                Modifier.weight(1f), highlighted = zoom, enabled = !textMode) { zoom = !zoom }
                            Box(Modifier.weight(1f)) {
                                ReaderAction("More", "Reader tools", AppIcons.Menu, "sop.tools", Modifier.fillMaxWidth()) { tools = !tools }
                                DropdownMenu(expanded = tools, onDismissRequest = { tools = false }) {
                                    if (WocsPdfText.supported()) {
                                        DropdownMenuItem(text = { Text("Search document") }, enabled = fingerprint != null,
                                            modifier = Modifier.testTag("sop.search.open"), onClick = { tools = false; showSearch = true })
                                        DropdownMenuItem(text = { Text(if (textMode) "Show original pages" else "Text view") }, enabled = fingerprint != null,
                                            modifier = Modifier.testTag("sop.text.toggle"), onClick = { tools = false; textMode = !textMode })
                                    } else DropdownMenuItem(text = { Text("Text tools require Android 15+; use a PDF app below.") }, enabled = false, onClick = {})
                                    DropdownMenuItem(text = { Text("Add study card") }, enabled = fingerprint != null && personal.cards.size < 1000,
                                        modifier = Modifier.testTag("sop.card.add"), onClick = { tools = false; addStudyCard = true })
                                    DropdownMenuItem(text = { Text("Add page note") }, enabled = fingerprint != null && personal.pdfNotes.size < 500,
                                        modifier = Modifier.testTag("sop.note.add"), onClick = { tools = false; addPageNote = true })
                                    DropdownMenuItem(text = { Text("Page notes") }, enabled = fingerprint != null,
                                        modifier = Modifier.testTag("sop.notes.open"), onClick = { tools = false; showPageNotes = true })
                                    DropdownMenuItem(text = { Text("Jump to page") }, enabled = !loading && page >= 0,
                                        modifier = Modifier.testTag("sop.jump.open"), onClick = {
                                            tools = false; jump = (page + 1).toString(); showJump = true
                                        })
                                    DropdownMenuItem(text = { Text("Open in PDF app") }, modifier = Modifier.testTag("sop.external"), onClick = {
                                        tools = false
                                        try {
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.sops", file)
                                            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                        } catch (_: ActivityNotFoundException) { error = "No PDF app installed. You can still read pages here." }
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    val studySource = fingerprint?.takeIf { page >= 0 }?.let { PdfStudyLink(sop, it, page) }
    if (addStudyCard && studySource != null) StudyCardEditor(personal, null, studySource, null, false, updatePersonal) { addStudyCard = false }
    if (addPageNote && studySource != null) PdfNoteEditor(studySource, null, false, updatePersonal) { addPageNote = false }
    if (showPageNotes && studySource != null) ToolDialog("Notes · PDF page ${page + 1}", { showPageNotes = false }) {
        val notes = personal.pdfNotes.filter { it.source == studySource }
        if (notes.isEmpty()) Text("No notes on this page yet.")
        notes.forEach { note ->
            Text(note.text)
            TextButton(onClick = { editNoteId = note.id }) { Text("Edit note") }
        }
        TextButton(onClick = { showPageNotes = false; addPageNote = true }, enabled = personal.pdfNotes.size < 500) { Text("Add page note") }
    }
    editNoteId?.let { id -> personal.pdfNotes.find { it.id == id }?.let { note -> PdfNoteEditor(note.source, note, false, updatePersonal) { editNoteId = null } } }
    if (showSearch) AlertDialog(onDismissRequest = { showSearch = false }, title = { Text("Search document") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(searchQuery, { if (it.length <= 200) searchQuery = it }, label = { Text("Search PDF text") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("sop.search.query"))
            if (textLoading) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Reading text: $textDone of $count pages") }
            else if (textError != null) {
                Text(textError!!)
                TextButton(onClick = { textRetry++ }) { Text("Retry text extraction") }
            } else if (searchQuery.isNotBlank()) {
                Text(if (searchResults.capped) "First ${WocsPdfText.MAX_RESULTS} matches" else if (searchResults.hits.size == 1) "1 match" else "${searchResults.hits.size} matches", modifier = Modifier.testTag("sop.search.status"))
                if (searchResults.hits.isEmpty()) Text("No matches. Scanned pages without embedded text cannot be searched here.")
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    searchResults.hits.forEachIndexed { index, hit ->
                        TextButton(onClick = { page = hit.page; highlight = searchQuery.trim(); searchJump = hit; textMode = true; showSearch = false },
                            modifier = Modifier.fillMaxWidth().testTag("sop.search.hit.$index")) {
                            Column(Modifier.fillMaxWidth()) {
                                Text("PDF page ${hit.page + 1}", style = MaterialTheme.typography.labelLarge)
                                Text(hit.snippet, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        } }, confirmButton = { TextButton(onClick = { showSearch = false }, modifier = Modifier.testTag("sop.search.close")) { Text("Close") } })
    if (showJump) AlertDialog(onDismissRequest = { showJump = false }, title = { Text("Jump to PDF page") },
        text = { OutlinedTextField(jump, { if (it.length <= 4 && it.all(Char::isDigit)) jump = it },
            label = { Text("PDF page (1–$count)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.testTag("sop.jump")) },
        confirmButton = {
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            TextButton(onClick = { page = jump.toInt() - 1; jump = ""; focus.clearFocus(); keyboard?.hide(); showJump = false },
                enabled = (jump.toIntOrNull() ?: 0) in 1..count, modifier = Modifier.testTag("sop.go")) { Text("Go") }
        }, dismissButton = { TextButton(onClick = { showJump = false }) { Text("Cancel") } })
    if (editBookmark) AlertDialog(onDismissRequest = { editBookmark = false }, title = { Text("Bookmark PDF page ${page + 1}") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(label, { if (it.length <= 100) label = it }, label = { Text("Bookmark label") }, singleLine = true, modifier = Modifier.testTag("sop.bookmark.label"))
            if (bookmarks.any { it.page == page }) TextButton(onClick = {
                val identity = fingerprint!!; val position = page
                update { it.bookmark(sop, identity, position, null) }; editBookmark = false
            }, modifier = Modifier.testTag("sop.bookmark.remove")) { Text("Remove bookmark") }
        } },
        confirmButton = { TextButton(onClick = {
            val identity = fingerprint!!; val position = page; val text = label.trim()
            update { it.bookmark(sop, identity, position, text) }; editBookmark = false
        }, enabled = label.isNotBlank(), modifier = Modifier.testTag("sop.bookmark.save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = { editBookmark = false }) { Text("Cancel") } })
    if (showBookmarks) AlertDialog(onDismissRequest = { showBookmarks = false }, title = { Text("Saved PDF pages") },
        text = { LazyColumn(Modifier.heightIn(max = 400.dp)) {
            items(bookmarks, key = { it.page }) { saved ->
                TextButton(onClick = { page = saved.page.coerceIn(0, count - 1); jump = ""; showBookmarks = false }, modifier = Modifier.fillMaxWidth().testTag("sop.saved.${saved.page}")) {
                    Column(Modifier.fillMaxWidth()) { Text(saved.label); Text("PDF page ${saved.page + 1}", style = MaterialTheme.typography.bodySmall) }
                }
            }
        } }, confirmButton = { TextButton(onClick = { showBookmarks = false }, modifier = Modifier.testTag("sop.bookmarks.close")) { Text("Close") } })
}

/** Short visible labels keep the whole action row reachable at enlarged text sizes. */
@Composable
private fun ReaderAction(label: String, description: String, icon: Int?, tag: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, highlighted: Boolean = false, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier.testTag(tag).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        colors = if (highlighted) ButtonDefaults.textButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer) else ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) AppIcon(icon, null) else Text("2×", style = MaterialTheme.typography.titleMedium, modifier = Modifier.heightIn(min = 24.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}


/** Page links never silently open a replaced document at an unrelated page. */
@Composable
internal fun LinkedSopReader(link: PdfStudyLink, preferences: WocsProgress, personal: PersonalTools,
    update: (WocsChange) -> Unit, updatePersonal: (PersonalChange) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    var valid by remember(link) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(link) {
        valid = withContext(Dispatchers.IO) {
            runCatching { val file = link.sop.file(context); WocsSopFiles.fingerprint(file) == link.fingerprint && link.page < WocsSopFiles.pages(file) }.getOrDefault(false)
        }
    }
    when (valid) {
        true -> key(link) { WocsSopReader(link.sop, preferences, update, personal, updatePersonal, link.page, close) }
        false -> AlertDialog(onDismissRequest = close, title = { Text("Source PDF unavailable") },
            text = { Text("${link.label}. Import the exact original PDF in Manual → WOCS → SOP references to reconnect this link. A replacement document may have different pages; your note or card is still saved.") },
            confirmButton = { TextButton(onClick = close) { Text("Close") } }, modifier = Modifier.testTag("study.source.missing"))
        null -> AlertDialog(onDismissRequest = close, title = { Text("Opening source") }, text = { LinearProgressIndicator(Modifier.fillMaxWidth()) }, confirmButton = {})
    }
}
