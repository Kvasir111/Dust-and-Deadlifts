package com.aft.tracker

import android.os.Build
import androidx.annotation.RequiresApi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class PdfTextHit(val page: Int, val offset: Int, val length: Int, val snippet: String)
internal data class PdfTextResults(val hits: List<PdfTextHit>, val capped: Boolean)

internal object WocsPdfText {
    fun supported(sdk: Int = Build.VERSION.SDK_INT) = sdk >= 35
    const val MAX_RESULTS = 100
    private const val MAX_CHARS = 4_000_000

    /** Embedded text only. The index is ephemeral, bounded and never written into fitness backups. */
    @RequiresApi(35)
    suspend fun extract(file: File, progress: (Int) -> Unit): List<String> = withContext(Dispatchers.IO) {
        WocsSopFiles.openRenderer(file).use { pdf ->
            var characters = 0
            List(pdf.pageCount) { index ->
                currentCoroutineContext().ensureActive()
                val text = pdf.openPage(index).use { page -> page.textContents.joinToString("\n\n") { it.text } }
                    .replace("\r\n", "\n").replace('\r', '\n')
                characters += text.length
                require(text.length <= 100_000 && characters <= MAX_CHARS) { "Document text exceeds the in-app search limit. Open it in a PDF app for text tools." }
                progress(index + 1)
                text
            }
        }
    }

    fun search(pages: List<String>, query: String): PdfTextResults {
        val term = query.trim()
        if (term.isEmpty() || term.length > 200) return PdfTextResults(emptyList(), false)
        val hits = mutableListOf<PdfTextHit>()
        pages.forEachIndexed { page, text ->
            var from = 0
            while (from <= text.length - term.length) {
                val index = text.indexOf(term, from, ignoreCase = true)
                if (index < 0) break
                if (hits.size == MAX_RESULTS) return PdfTextResults(hits, true)
                val start = (index - 45).coerceAtLeast(0)
                val end = (index + term.length + 75).coerceAtMost(text.length)
                val snippet = (if (start > 0) "…" else "") + text.substring(start, end).replace(Regex("\\s+"), " ") + if (end < text.length) "…" else ""
                hits += PdfTextHit(page, index, term.length, snippet)
                from = index + term.length
            }
        }
        return PdfTextResults(hits, false)
    }
}
