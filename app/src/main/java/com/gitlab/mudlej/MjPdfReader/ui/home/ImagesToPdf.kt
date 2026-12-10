// Written for Glass PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Builds one PDF from several pictures, one picture per page, and saves it in Downloads. */
object ImagesToPdf {

    private const val PAGE_WIDTH_POINTS = 595
    private const val MAX_SIDE_PIXELS = 2200

    class Result(val uri: Uri, val displayName: String)

    suspend fun create(
        context: Context,
        images: List<Uri>,
        fileName: String,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Result? = withContext(Dispatchers.IO) {
        val name = cleanName(fileName)
        val document = PdfDocument()
        try {
            var pageNumber = 1
            images.forEachIndexed { index, uri ->
                val bitmap = decode(context, uri)
                if (bitmap != null) {
                    addPage(document, bitmap, pageNumber++)
                    bitmap.recycle()
                }
                onProgress(index + 1, images.size)
            }
            if (pageNumber == 1) return@withContext null
            save(context, document, name)
        } catch (e: Exception) {
            null
        } finally {
            document.close()
        }
    }

    private fun addPage(document: PdfDocument, bitmap: Bitmap, number: Int) {
        val pageHeight = (PAGE_WIDTH_POINTS.toFloat() * bitmap.height / bitmap.width).toInt().coerceAtLeast(1)
        val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH_POINTS, pageHeight, number).create()
        val page = document.startPage(info)
        val canvas: Canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val scale = PAGE_WIDTH_POINTS.toFloat() / bitmap.width
        val matrix = Matrix().apply { postScale(scale, scale) }
        canvas.drawBitmap(bitmap, matrix, paint)
        document.finishPage(page)
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE_PIXELS) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return null

        val rotation = try {
            resolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) {
            0f
        }
        if (rotation == 0f) return decoded
        val matrix = Matrix().apply { postRotate(rotation) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun save(context: Context, document: PdfDocument, name: String): Result? {
        val fileName = "$name.pdf"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { write(document, it) } ?: return null
            Result(uri, fileName)
        } else {
            val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            folder.mkdirs()
            val target = uniqueFile(folder, fileName)
            FileOutputStream(target).use { write(document, it) }
            Result(Uri.fromFile(target), target.name)
        }
    }

    private fun write(document: PdfDocument, stream: OutputStream) {
        document.writeTo(stream)
        stream.flush()
    }

    private fun uniqueFile(folder: File, fileName: String): File {
        var file = File(folder, fileName)
        var counter = 1
        val base = fileName.removeSuffix(".pdf")
        while (file.exists()) file = File(folder, "$base ($counter).pdf").also { counter++ }
        return file
    }

    private fun cleanName(raw: String): String {
        val cleaned = raw.trim().removeSuffix(".pdf").replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return cleaned.ifBlank { "Images" }
    }
}
