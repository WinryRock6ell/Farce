package com.jotnotes.app.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.core.content.FileProvider
import com.jotnotes.app.data.Attachment
import com.jotnotes.app.data.Note
import java.io.File

/** Exports a note as a real PDF using the platform text layout engine. */
object PdfExport {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48f
    private const val TITLE_GAP = 20f

    fun export(context: Context, note: Note, notebookName: String): File {
        val titleText = note.displayTitle
        val titlePaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 12f
            color = Color.BLACK
        }
        val width = (PAGE_WIDTH - 2 * MARGIN).toInt()
        val title = StaticLayout.Builder
            .obtain(titleText, 0, titleText.length, titlePaint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        val body = StaticLayout.Builder
            .obtain(styledText(note), 0, note.text.length, bodyPaint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.35f)
            .build()

        val document = PdfDocument()
        val contentHeight = (PAGE_HEIGHT - 2 * MARGIN).toInt()
        val total = title.height + TITLE_GAP + body.height
        var offset = 0f
        var pageNumber = 1
        while (offset < total - 1f || pageNumber == 1) {
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create(),
            )
            val canvas = page.canvas
            canvas.save()
            canvas.clipRect(MARGIN, MARGIN, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - MARGIN)
            canvas.translate(MARGIN, MARGIN - offset)
            title.draw(canvas)
            canvas.translate(0f, title.height + TITLE_GAP)
            body.draw(canvas)
            canvas.restore()
            document.finishPage(page)
            offset += contentHeight
            pageNumber++
            if (pageNumber > 60) break
        }

        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(directory, safeFileName(titleText) + ".pdf")
        file.outputStream().use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun styledText(note: Note): SpannableString {
        val text = note.text
        val spannable = SpannableString(text)
        note.spans.forEach { span ->
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(0, text.length)
            if (end <= start) return@forEach
            val style = when {
                span.bold && span.italic -> Typeface.BOLD_ITALIC
                span.bold -> Typeface.BOLD
                span.italic -> Typeface.ITALIC
                else -> -1
            }
            if (style != -1) {
                spannable.setSpan(
                    StyleSpan(style),
                    start,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            if (span.underline) {
                spannable.setSpan(
                    UnderlineSpan(),
                    start,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
        return spannable
    }

    private fun safeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(60).ifBlank { "note" }
}

/** Sharing and opening attachments through the app's FileProvider. */
object Files {

    fun share(context: Context, file: File, mime: String) {
        val uri = uriFor(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享"))
    }

    fun open(context: Context, file: File, mime: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uriFor(context, file), mime.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024f / 1024f)
        bytes >= 1024 -> String.format("%.0f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
