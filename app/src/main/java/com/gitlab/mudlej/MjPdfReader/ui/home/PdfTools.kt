// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.shockwave.pdfium.PdfiumCore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min

/** Page tools that write a new file to Downloads. The original PDF is never changed. */
object PdfTools {

    private var initialized = false

    private fun init(context: Context) {
        if (!initialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            initialized = true
        }
    }

    fun displayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0).orEmpty().removeSuffix(".pdf").removeSuffix(".PDF")
        }
        return "document"
    }

    /** Page count, read with PDFium. Fails for password-protected files. */
    fun pageCount(context: Context, uri: Uri): Int {
        val core = PdfiumCore(context)
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot open the PDF")
        val doc = core.newDocument(fd)
        try {
            return core.getPageCount(doc)
        } finally {
            core.closeDocument(doc)
        }
    }

    /** "1-3,5,8-" becomes zero-based page numbers. Returns null if the text is not valid. */
    fun parseRanges(text: String, pageCount: Int): List<Int>? {
        val pages = sortedSetOf<Int>()
        for (part in text.split(',')) {
            val p = part.trim()
            if (p.isEmpty()) continue
            val bits = p.split('-')
            try {
                when (bits.size) {
                    1 -> pages.add(bits[0].trim().toInt() - 1)
                    2 -> {
                        val start = if (bits[0].isBlank()) 1 else bits[0].trim().toInt()
                        val end = if (bits[1].isBlank()) pageCount else bits[1].trim().toInt()
                        if (start > end) return null
                        for (n in start..end) pages.add(n - 1)
                    }
                    else -> return null
                }
            } catch (e: NumberFormatException) {
                return null
            }
        }
        val valid = pages.filter { it in 0 until pageCount }
        return valid.ifEmpty { null }
    }

    private fun load(context: Context, uri: Uri): PDDocument {
        init(context)
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open the PDF")
        return input.use { PDDocument.load(it, MemoryUsageSetting.setupMixed(24L * 1024 * 1024)) }
    }

    fun extract(context: Context, uri: Uri, pages: List<Int>, baseName: String): Uri? {
        val source = load(context, uri)
        val out = PDDocument()
        try {
            pages.forEach { out.importPage(source.getPage(it)) }
            return DownloadsWriter.write(context, "${baseName}_extract.pdf", "application/pdf") { out.save(it) }
        } finally {
            out.close()
            source.close()
        }
    }

    fun deletePages(context: Context, uri: Uri, pages: List<Int>, baseName: String): Uri? {
        val doc = load(context, uri)
        try {
            require(pages.size < doc.numberOfPages) { "Cannot delete every page" }
            pages.sortedDescending().forEach { doc.removePage(it) }
            return DownloadsWriter.write(context, "${baseName}_deleted.pdf", "application/pdf") { doc.save(it) }
        } finally {
            doc.close()
        }
    }

    fun reverse(context: Context, uri: Uri, baseName: String): Uri? {
        val source = load(context, uri)
        val out = PDDocument()
        try {
            for (i in source.numberOfPages - 1 downTo 0) out.importPage(source.getPage(i))
            return DownloadsWriter.write(context, "${baseName}_reversed.pdf", "application/pdf") { out.save(it) }
        } finally {
            out.close()
            source.close()
        }
    }

    fun merge(context: Context, uris: List<Uri>, name: String): Uri? {
        val sources = ArrayList<PDDocument>()
        val out = PDDocument()
        try {
            for (uri in uris) {
                val doc = load(context, uri)
                sources.add(doc)
                for (page in doc.pages) out.importPage(page)
            }
            return DownloadsWriter.write(context, "$name.pdf", "application/pdf") { out.save(it) }
        } finally {
            out.close()
            sources.forEach { runCatching { it.close() } }
        }
    }

    fun protect(context: Context, uri: Uri, password: String, baseName: String): Uri? {
        val doc = load(context, uri)
        try {
            val policy = StandardProtectionPolicy(password, password, AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            return DownloadsWriter.write(context, "${baseName}_protected.pdf", "application/pdf") { doc.save(it) }
        } finally {
            doc.close()
        }
    }

    /** Renders pages with PDFium and saves one image per page. Returns how many were saved. */
    fun exportImages(context: Context, uri: Uri, pages: List<Int>, png: Boolean, baseName: String): Int {
        val core = PdfiumCore(context)
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot open the PDF")
        val doc = core.newDocument(fd)
        var saved = 0
        try {
            for (index in pages) {
                core.openPage(doc, index)
                val w = core.getPageWidthPoint(doc, index)
                val h = core.getPageHeightPoint(doc, index)
                val scale = min(2f, 2400f / max(w, h).coerceAtLeast(1))
                val bw = (w * scale).toInt().coerceAtLeast(1)
                val bh = (h * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                core.renderPageBitmap(doc, bitmap, index, 0, 0, bw, bh)
                val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val ext = if (png) "png" else "jpg"
                val mime = if (png) "image/png" else "image/jpeg"
                val result = DownloadsWriter.write(context, "${baseName}_${index + 1}.$ext", mime, baseName) {
                    bitmap.compress(format, 92, it)
                }
                bitmap.recycle()
                core.closePage(doc, index)
                if (result != null) saved++
            }
        } finally {
            core.closeDocument(doc)
        }
        return saved
    }
}

/** Saves a file in the public Downloads folder. */
object DownloadsWriter {

    fun write(
        context: Context,
        displayName: String,
        mime: String,
        subFolder: String? = null,
        block: (OutputStream) -> Unit,
    ): Uri? {
        val clean = displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val folder = subFolder?.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, clean)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + (if (folder != null) "/$folder" else "")
                )
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { block(it) } ?: return null
            uri
        } else {
            val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = if (folder != null) File(root, folder) else root
            dir.mkdirs()
            var file = File(dir, clean)
            var n = 1
            val stem = clean.substringBeforeLast('.')
            val ext = clean.substringAfterLast('.', "")
            while (file.exists()) file = File(dir, "$stem ($n).$ext").also { n++ }
            FileOutputStream(file).use { block(it) }
            Uri.fromFile(file)
        }
    }
}
