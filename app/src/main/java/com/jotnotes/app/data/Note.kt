package com.jotnotes.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * A single note. Notes are stored as one JSON file per note, which keeps the
 * on-disk format readable, easy to back up and impossible to corrupt as a whole.
 */
data class Note(
    val id: String,
    val title: String = "",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val archived: Boolean = false,
    val trashed: Boolean = false,
    val trashedAt: Long = 0L,
    val tags: List<String> = emptyList(),
) {
    /** Title used in lists: the explicit title, else the first meaningful line. */
    val displayTitle: String
        get() = title.trim().ifEmpty { firstLine().ifEmpty { "无标题笔记" } }

    fun firstLine(): String {
        val line = content.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
        return line.trimStart('#', '>', '-', '*', '+', ' ').trim().take(80)
    }

    /**
     * One or two lines of plain text used as a preview in the note list.
     * Computed once per instance: the list recomposes on every scroll frame and
     * this used to run four regular expressions each time.
     */
    val snippet: String by lazy {
        val collapsed = content
            .replace(CODE_FENCE, " ")
            .replace(IMAGE, " ")
            .replace(LINK) { it.groupValues[1] }
            .replace(MARKUP, "")
            .replace(WHITESPACE, " ")
            .trim()
        collapsed.take(120)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("content", content)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("pinned", pinned)
        put("favorite", favorite)
        put("archived", archived)
        put("trashed", trashed)
        put("trashedAt", trashedAt)
        put("tags", JSONArray(tags))
    }

    companion object {
        private val CODE_FENCE = Regex("```[\\s\\S]*?```")
        private val IMAGE = Regex("!\\[[^\\]]*\\]\\([^)]*\\)")
        private val LINK = Regex("\\[([^\\]]*)\\]\\([^)]*\\)")
        private val MARKUP = Regex("[#>*`_~]+")
        private val WHITESPACE = Regex("\\s+")

        fun fromJson(json: JSONObject): Note = Note(
            id = json.optString("id"),
            title = json.optString("title", ""),
            content = json.optString("content", ""),
            createdAt = json.optLong("createdAt", 0L),
            updatedAt = json.optLong("updatedAt", 0L),
            pinned = json.optBoolean("pinned", false),
            favorite = json.optBoolean("favorite", false),
            archived = json.optBoolean("archived", false),
            trashed = json.optBoolean("trashed", false),
            trashedAt = json.optLong("trashedAt", 0L),
            tags = json.optJSONArray("tags")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optString(index).takeIf { it.isNotBlank() }
                }
            } ?: emptyList(),
        )
    }
}
