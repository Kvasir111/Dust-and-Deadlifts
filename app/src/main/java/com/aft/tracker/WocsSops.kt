package com.aft.tracker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.InputStream

enum class WocsSop(val title: String, val description: String) {
    BARRACKS("Barracks SOP", "Room layouts, equipment displays and barracks standards."),
    WOC("WOC SOP", "Candidate policies, procedures and responsibilities.");

    fun file(context: Context) = File(context.filesDir, "sops/${name.lowercase()}.pdf")
}

/** Personal copies only: never bundled into an APK or the fitness JSON backup. */
internal object WocsSopFiles {
    private const val MAX_BYTES = 30L * 1024 * 1024

    fun openRenderer(file: File): PdfRenderer {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return try { PdfRenderer(descriptor) } catch (e: Exception) { descriptor.close(); throw e }
    }

    @Synchronized fun pages(file: File): Int = openRenderer(file).use { it.pageCount }
    fun fingerprint(file: File): String = file.inputStream().use { input ->
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        while (true) { val read = input.read(buffer); if (read < 0) break; digest.update(buffer, 0, read) }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    /** Validate before atomic replacement; canceled/invalid imports leave the old copy intact. */
    @Synchronized fun import(context: Context, sop: WocsSop, input: InputStream) {
        val destination = sop.file(context)
        check(destination.parentFile!!.let { it.isDirectory || it.mkdirs() })
        val temp = File.createTempFile("import-", ".pdf", destination.parentFile)
        try {
            input.use { source ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var count = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        count += read
                        require(count <= MAX_BYTES) { "Choose a PDF smaller than 30 MB." }
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
            require(pages(temp) in 1..1000) { "Choose a PDF with 1–1,000 pages." }
            check(temp.renameTo(destination)) { "Could not save this PDF. The previous copy is unchanged." }
        } finally { temp.delete() }
    }

    @Synchronized fun render(file: File, index: Int): Bitmap = openRenderer(file).use { pdf ->
        pdf.openPage(index).use { page ->
            // Bound each bitmap to ~13 MB, including unusually tall imported pages.
            val scale = minOf(1800f / page.width, 1800f / page.height)
            val bitmap = createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1))
            try {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            } catch (e: Exception) { bitmap.recycle(); throw e }
        }
    }
}
