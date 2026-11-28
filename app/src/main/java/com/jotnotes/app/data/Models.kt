package com.jotnotes.app.data

import org.json.JSONArray
import org.json.JSONObject

/** A styling range over a note's plain text. Spans never overlap once normalized. */
data class TextSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
) {
    val isEmpty: Boolean get() = end <= start || (!bold && !italic && !underline)

    fun toJson(): JSONObject = JSONObject().apply {
        put("s", start)
        put("e", end)
        put("b", bold)
        put("i", italic)
        put("u", underline)
    }

    companion object {
        fun fromJson(json: JSONObject) = TextSpan(
            start = json.optInt("s"),
            end = json.optInt("e"),
            bold = json.optBoolean("b"),
            italic = json.optBoolean("i"),
            underline = json.optBoolean("u"),
        )
    }
}

/** One file attached to a note; [stored] is the name inside the note's file folder. */
data class Attachment(
    val id: String,
    val name: String,
    val mime: String,
    val stored: String,
    val size: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mime", mime)
        put("stored", stored)
        put("size", size)
    }

    companion object {
        fun fromJson(json: JSONObject) = Attachment(
            id = json.optString("id"),
            name = json.optString("name"),
            mime = json.optString("mime"),
            stored = json.optString("stored"),
            size = json.optLong("size"),
        )
    }
}

data class Note(
    val id: String,
    val notebookId: String,
    val title: String = "",
    val text: String = "",
    val spans: List<TextSpan> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val palette: Int = 0,
    val trashed: Boolean = false,
    val trashedAt: Long = 0L,
    val tags: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    val displayTitle: String
        get() {
            title.trim().takeIf { it.isNotEmpty() }?.let { return it }
            val first = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            return first.take(60).ifEmpty { "无标题" }
        }

    val snippet: String by lazy {
        text.lineSequence().filter { it.isNotBlank() }.joinToString(" ").trim().take(90)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("notebookId", notebookId)
        put("title", title)
        put("text", text)
        put("spans", JSONArray(spans.map { it.toJson() }))
        put("attachments", JSONArray(attachments.map { it.toJson() }))
        put("palette", palette)
        put("trashed", trashed)
        put("trashedAt", trashedAt)
        put("tags", JSONArray(tags))
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(json: JSONObject) = Note(
            id = json.optString("id"),
            notebookId = json.optString("notebookId"),
            title = json.optString("title", ""),
            // `content` is the pre-2.0 markdown field; keep old files readable.
            text = json.optString("text", json.optString("content", "")),
            spans = json.optJSONArray("spans").toSpans(),
            attachments = json.optJSONArray("attachments").toAttachments(),
            palette = json.optInt("palette", 0),
            trashed = json.optBoolean("trashed", false),
            trashedAt = json.optLong("trashedAt", 0L),
            tags = json.optJSONArray("tags")?.let { array ->
                (0 until array.length()).mapNotNull { index -> array.optString(index).takeIf { it.isNotBlank() } }
            } ?: emptyList(),
            createdAt = json.optLong("createdAt", 0L),
            updatedAt = json.optLong("updatedAt", 0L),
        )

        private fun JSONArray?.toSpans(): List<TextSpan> = this?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { TextSpan.fromJson(it) }
            }
        } ?: emptyList()

        private fun JSONArray?.toAttachments(): List<Attachment> = this?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { Attachment.fromJson(it) }
            }
        } ?: emptyList()
    }
}

data class Notebook(
    val id: String,
    val name: String,
    val palette: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("palette", palette)
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(json: JSONObject) = Notebook(
            id = json.optString("id"),
            name = json.optString("name"),
            palette = json.optInt("palette", 0),
            createdAt = json.optLong("createdAt", 0L),
        )
    }
}
