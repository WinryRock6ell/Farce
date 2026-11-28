package com.jotnotes.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.jotnotes.app.data.Note
import java.io.File

/** Exporting and sharing must always work, otherwise the data is not really yours. */
object Export {

    fun markdownOf(note: Note): String = buildString {
        append("# ").append(note.displayTitle).append("\n\n")
        append(note.content)
        if (note.tags.isNotEmpty()) {
            append("\n\n---\n\n标签：")
            append(note.tags.joinToString(" ") { tag -> "#$tag" })
        }
        append("\n")
    }

    fun writeMarkdown(context: Context, uri: Uri, note: Note): Boolean = runCatching {
        val stream = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
        stream.use { output ->
            output.write(markdownOf(note).toByteArray(Charsets.UTF_8))
        }
        true
    }.getOrDefault(false)

    fun shareMarkdown(context: Context, note: Note) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, safeFileName(note.displayTitle) + ".md")
        file.writeText(markdownOf(note))
        shareFile(context, file, "text/markdown")
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享"))
    }

    fun copyToClipboard(context: Context, text: String, label: String = "笔记") {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun safeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(60).ifBlank { "note" }
}
