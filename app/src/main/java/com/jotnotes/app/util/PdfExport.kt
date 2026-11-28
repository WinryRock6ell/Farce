package com.jotnotes.app.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.core.content.FileProvider
import com.jotnotes.app.data.Attachment
import com.jotnotes.app.data.Note
import com.jotnotes.app.data.NoteBlock
import java.io.File

/** Exports a note as a real PDF: text blocks with styles, images drawn in flow. */
object PdfExport {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48f
    private const val TITLE_GAP = 20f
    private const val BLOCK_GAP = 12f

    fun export(
        context: Context,
        note: Note,
        notebookName: String,
        fileFor: (Attachment) -> File,
    ): File {
        val contentWidth = (PAGE_WIDTH - 2 * MARGIN).toInt()
        val document = PdfDocument()
        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        var canvas = page.canvas
        var y = MARGIN

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create(),
            )
            canvas = page.canvas
            y = MARGIN
        }

        fun remaining() = PAGE_HEIGHT - MARGIN - y

        val titleText = note.displayTitle
        val titlePaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleLayout = layoutOf(titleText, titlePaint, contentWidth)
        canvas.save()
        canvas.translate(MARGIN, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + TITLE_GAP

        val bodyPaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 12f
            color = Color.BLACK
        }

        note.blocks.forEach { block ->
            if (block.imageId != null) {
                val attachment = note.attachment(block.imageId)
                val bitmap = attachment?.let { decode(fileFor(it), contentWidth) }
                if (bitmap != null) {
                    val drawWidth = contentWidth.toFloat()
                    val drawHeight = drawWidth * bitmap.height / bitmap.width
                    if (drawHeight + 4f > remaining()) newPage()
                    canvas.drawBitmap(
                        bitmap,
                        null,
                        RectF(MARGIN, y, MARGIN + drawWidth, y + drawHeight),
                        null,
                    )
                    y += drawHeight + BLOCK_GAP
                }
            } else {
                val layout = layoutOf(styled(block), bodyPaint, contentWidth)
                var offset = 0f
                while (offset < layout.height) {
                    if (remaining() < 30f) newPage()
                    val slice = minOf(layout.height - offset, remaining())
                    canvas.save()
                    canvas.clipRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + slice)
                    canvas.translate(MARGIN, y - offset)
                    layout.draw(canvas)
                    canvas.restore()
                    y += slice + 4f
                    offset += slice
                    if (offset < layout.height) newPage()
                }
                y += BLOCK_GAP
            }
        }

        document.finishPage(page)
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(directory, safeFileName(titleText) + ".pdf")
        file.outputStream().use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun layoutOf(text: CharSequence, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.4f)
            .build()

    private fun styled(block: NoteBlock): SpannableString {
        val text = block.text
        val spannable = SpannableString(text)
        block.spans.forEach { span ->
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
                spannable.setSpan(StyleSpan(style), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (span.underline) {
                spannable.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (span.highlight > 0) {
                spannable.setSpan(
                    BackgroundColorSpan(highlightColor(span.highlight).toArgb()),
                    start,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
        return spannable
    }

    private fun decode(file: File, maxWidth: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxWidth * 2) sample *= 2
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private fun safeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(60).ifBlank { "note" }
}

/** Sharing and opening files through the app's FileProvider. */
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
