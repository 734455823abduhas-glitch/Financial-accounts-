package com.example.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

sealed class SaveResult {
    data class SavedToDownloads(val displayName: String) : SaveResult()
    data object RequiresSafPicker : SaveResult()
    data class Error(val message: String) : SaveResult()
}

object ShareHelper {

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    /**
     * Zero-permission save into Downloads/Mizan using MediaStore (Android 10+ / API 29+).
     * On API 24-28 returns RequiresSafPicker so caller opens SAF CreateDocument instead.
     */
    fun saveToDownloads(context: Context, sourceFile: File, mimeType: String): SaveResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return SaveResult.RequiresSafPicker
        }

        val resolver = context.contentResolver
        var pendingUri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Mizan")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val insertedUri = resolver.insert(collection, values)
                ?: throw java.io.IOException("MediaStore returned null URI")
            pendingUri = insertedUri

            val output = resolver.openOutputStream(insertedUri)
                ?: throw java.io.IOException("Failed to open MediaStore output stream")
            output.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                out.flush()
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            val updatedRows = resolver.update(insertedUri, publishValues, null, null)
            if (updatedRows <= 0) {
                throw java.io.IOException("MediaStore could not publish the completed download")
            }

            pendingUri = null
            SaveResult.SavedToDownloads("Downloads/Mizan/${sourceFile.name}")
        } catch (error: Exception) {
            pendingUri?.let { uri ->
                runCatching { resolver.delete(uri, null, null) }
            }
            SaveResult.Error(error.localizedMessage ?: "Unknown storage error")
        }
    }

    fun copyFileToUri(context: Context, sourceFile: File, destUri: Uri): Boolean {
        return runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
                true
            } ?: false
        }.getOrDefault(false)
    }

    /**
     * Copies a user-picked logo image into private app storage (max 512px PNG)
     * so it persists permanently offline across restarts without expiring URI grants.
     */
    fun persistLogoLocally(context: Context, sourceUri: Uri): String? {
        return runCatching {
            val original = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null

            val maxDim = 512f
            val scale = minOf(maxDim / original.width, maxDim / original.height, 1f)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt().coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else original

            val logoFile = File(context.filesDir, "company_logo.png")
            FileOutputStream(logoFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            if (scaled !== original) scaled.recycle()
            original.recycle()
            logoFile.absolutePath
        }.getOrNull()
    }

    fun printPdfFile(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        var sourcePageCount = 0
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                try {
                    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            sourcePageCount = renderer.pageCount
                        }
                    }
                    val info = PrintDocumentInfo.Builder(pdfFile.name)
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(sourcePageCount)
                        .build()
                    callback?.onLayoutFinished(info, true)
                } catch (error: Exception) {
                    callback?.onLayoutFailed(error.localizedMessage ?: "Could not read PDF page count")
                }
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (cancellationSignal?.isCanceled == true || destination == null) {
                    callback?.onWriteCancelled()
                    return
                }

                val selectedPages = if (pages.isNullOrEmpty() || pages.any { it == PageRange.ALL_PAGES }) {
                    (0 until sourcePageCount).toList()
                } else {
                    pages.asSequence()
                        .flatMap { range -> (range.start..range.end).asSequence() }
                        .filter { it in 0 until sourcePageCount }
                        .distinct()
                        .sorted()
                        .toList()
                }

                if (selectedPages.isEmpty()) {
                    callback?.onWriteFinished(emptyArray())
                    return
                }

                val outputPdf = PdfDocument()
                try {
                    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            selectedPages.forEachIndexed { outputIndex, sourceIndex ->
                                if (cancellationSignal?.isCanceled == true) {
                                    throw java.util.concurrent.CancellationException("Print job cancelled")
                                }
                                val sourcePage = renderer.openPage(sourceIndex)
                                try {
                                    val scale = 2
                                    val width = (sourcePage.width * scale).coerceAtLeast(1)
                                    val height = (sourcePage.height * scale).coerceAtLeast(1)
                                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                    try {
                                        sourcePage.render(
                                            bitmap,
                                            null,
                                            null,
                                            PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                                        )
                                        val outputPage = outputPdf.startPage(
                                            PdfDocument.PageInfo.Builder(width, height, outputIndex + 1).create()
                                        )
                                        outputPage.canvas.drawBitmap(bitmap, 0f, 0f, null)
                                        outputPdf.finishPage(outputPage)
                                    } finally {
                                        bitmap.recycle()
                                    }
                                } finally {
                                    sourcePage.close()
                                }
                            }
                        }
                    }

                    FileOutputStream(destination.fileDescriptor).use { output ->
                        outputPdf.writeTo(output)
                        output.flush()
                    }
                    val writtenRanges = if (pages.isNullOrEmpty() || pages.any { it == PageRange.ALL_PAGES }) {
                        arrayOf(PageRange.ALL_PAGES)
                    } else {
                        selectedPages.map { PageRange(it, it) }.toTypedArray()
                    }
                    callback?.onWriteFinished(writtenRanges)
                } catch (error: java.util.concurrent.CancellationException) {
                    callback?.onWriteCancelled()
                } catch (error: Exception) {
                    callback?.onWriteFailed(error.localizedMessage ?: "Failed to prepare selected PDF pages")
                } finally {
                    outputPdf.close()
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }
}
}
