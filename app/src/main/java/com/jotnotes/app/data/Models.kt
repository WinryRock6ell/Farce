package com.jotnotes.app.data

import org.json.JSONArray
import org.json.JSONObject

/** A styling range over one block's text. Spans never overlap once normalized. */
data class TextSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    /** 0 = none, 1..4 = highlight palette index. */
    val highlight: Int = 0,
) {
    val isEmpty: Boolean
        get() = end <= start || (!bold && !italic && !underline && highlight == 0)

    fun toJson(): JSONObject = JSONObject().apply {
        put("s", start)
        put("e", end)
        put("b", bold)
        put("i", italic)
        put("u", underline)
        put("h", highlight)
    }

    companion object {
        fun fromJson(json: JSONObject) = TextSpan(
            start = json.optInt("s"),
            end = json.optInt("e"),
            bold = json.optBoolean("b"),
            italic = json.optBoolean("i"),
            underline = json.optBoolean("u"),
            highlight = json.optInt("h", 0),
        )
    }
}

/** One file attached to a note; [stored] is the name inside the note's folder. */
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

/**
 * A note is a list of blocks: runs of text separated by images. Images are real
 * blocks so text flows above and below them instead of living in an attachment strip.
 */
data class NoteBlock(
    val id: String,
    val text: String = "",
    /** When set, this block is an image and [text] is unused. */
    val imageId: String? = null,
    val spans: List<TextSpan> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("image", imageId ?: JSONObject.NULL)
        put("spans", JSONArray(spans.map { it.toJson() }))
    }

    companion object {
        fun fromJson(json: JSONObject) = NoteBlock(
            id = json.optString("id"),
            text = json.optString("text", ""),
            imageId = json.optString("image", "").takeIf { it.isNotEmpty() },
            spans = json.optJSONArray("spans")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { TextSpan.fromJson(it) }
                }
            } ?: emptyList(),
        )
    }
}

data class Note(
    val id: String,
    val notebookId: String,
    val title: String = "",
    val blocks: List<NoteBlock> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val palette: Int = 0,
    /** 0 = 小, 1 = 标准, 2 = 大. */
    val fontScale: Int = 1,
    val trashed: Boolean = false,
    val trashedAt: Long = 0L,
    val tags: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    val plainText: String
        get() = blocks.filter { it.imageId == null }.joinToString("\n") { it.text }

    val displayTitle: String
        get() {
            title.trim().takeIf { it.isNotEmpty() }?.let { return it }
            val first = plainText.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            return first.take(60).ifEmpty { "无标题" }
        }

    val snippet: String by lazy {
        plainText.lineSequence().filter { it.isNotBlank() }.joinToString(" ").trim().take(90)
    }

    val images: List<NoteBlock> get() = blocks.filter { it.imageId != null }

    fun attachment(id: String?): Attachment? = attachments.firstOrNull { it.id == id }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("notebookId", notebookId)
        put("title", title)
        put("blocks", JSONArray(blocks.map { it.toJson() }))
        put("attachments", JSONArray(attachments.map { it.toJson() }))
        put("palette", palette)
        put("fontScale", fontScale)
        put("trashed", trashed)
        put("trashedAt", trashedAt)
        put("tags", JSONArray(tags))
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(json: JSONObject): Note {
            val blocks = json.optJSONArray("blocks")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { NoteBlock.fromJson(it) }
                }
            }
            return Note(
                id = json.optString("id"),
                notebookId = json.optString("notebookId"),
                title = json.optString("title", ""),
                // Pre-block notes kept a single text field (and earlier, `content`).
                blocks = blocks ?: listOf(
                    NoteBlock(
                        id = "legacy",
                        text = json.optString("text", json.optString("content", "")),
                        spans = json.optJSONArray("spans")?.let { array ->
                            (0 until array.length()).mapNotNull { index ->
                                array.optJSONObject(index)?.let { TextSpan.fromJson(it) }
                            }
                        } ?: emptyList(),
                    ),
                ),
                attachments = json.optJSONArray("attachments")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        array.optJSONObject(index)?.let { Attachment.fromJson(it) }
                    }
                } ?: emptyList(),
                palette = json.optInt("palette", 0),
                fontScale = json.optInt("fontScale", 1),
                trashed = json.optBoolean("trashed", false),
                trashedAt = json.optLong("trashedAt", 0L),
                tags = json.optJSONArray("tags")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        array.optString(index).takeIf { it.isNotBlank() }
                    }
                } ?: emptyList(),
                createdAt = json.optLong("createdAt", 0L),
                updatedAt = json.optLong("updatedAt", 0L),
            )
        }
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
