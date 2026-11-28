package com.jotnotes.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * File backed store: one JSON file per note and per notebook, plus a folder per
 * note for its attachments. No database, no network, easy to copy out.
 */
class Store(root: File) {

    private val notesDir = File(root, "notes").apply { mkdirs() }
    private val notebooksDir = File(root, "notebooks").apply { mkdirs() }
    private val filesDir = File(root, "files").apply { mkdirs() }

    private val mutex = Mutex()

    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes.asStateFlow()

    private val _notebooks = MutableStateFlow<List<Notebook>>(emptyList())
    val notebooks: StateFlow<List<Notebook>> = _notebooks.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _notes.value = readAll(notesDir) { Note.fromJson(JSONObject(it)) }
                .sortedByDescending { it.updatedAt }
            _notebooks.value = readAll(notebooksDir) { Notebook.fromJson(JSONObject(it)) }
                .sortedBy { it.createdAt }
        }
    }

    suspend fun upsertNote(note: Note) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeAtomic(File(notesDir, "${note.id}.json"), note.toJson().toString())
            _notes.update { current ->
                (current.filterNot { it.id == note.id } + note).sortedByDescending { it.updatedAt }
            }
        }
    }

    /** Puts a note into the in-memory list immediately, before the disk write. */
    fun cacheNote(note: Note) {
        _notes.update { current ->
            (current.filterNot { it.id == note.id } + note).sortedByDescending { it.updatedAt }
        }
    }

    fun cacheNotebook(notebook: Notebook) {
        _notebooks.update { current ->
            (current.filterNot { it.id == notebook.id } + notebook).sortedBy { it.createdAt }
        }
    }

    fun deleteAttachmentFile(noteId: String, attachment: Attachment) {
        File(File(filesDir, noteId), attachment.stored).delete()
    }

    suspend fun upsertNotebook(notebook: Notebook) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeAtomic(File(notebooksDir, "${notebook.id}.json"), notebook.toJson().toString())
            _notebooks.update { current ->
                (current.filterNot { it.id == notebook.id } + notebook).sortedBy { it.createdAt }
            }
        }
    }

    suspend fun deleteNotebook(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            File(notebooksDir, "$id.json").delete()
            _notebooks.update { current -> current.filterNot { it.id == id } }
            _notes.value.filter { it.notebookId == id }.forEach { note -> deleteNoteFiles(note.id) }
            _notes.update { current -> current.filterNot { it.notebookId == id } }
        }
    }

    suspend fun setTrashed(id: String, trashed: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val note = _notes.value.firstOrNull { it.id == id } ?: return@withLock
            val updated = note.copy(
                trashed = trashed,
                trashedAt = if (trashed) System.currentTimeMillis() else 0L,
            )
            writeAtomic(File(notesDir, "${id}.json"), updated.toJson().toString())
            _notes.update { current -> current.map { if (it.id == id) updated else it } }
        }
    }

    suspend fun deleteForever(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            deleteNoteFiles(id)
            _notes.update { current -> current.filterNot { it.id == id } }
        }
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _notes.value.filter { it.trashed }.forEach { deleteNoteFiles(it.id) }
            _notes.update { current -> current.filterNot { it.trashed } }
        }
    }

    suspend fun purgeExpiredTrash(maxAgeMillis: Long = TRASH_MAX_AGE) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val expired = _notes.value.filter { it.trashed && it.trashedAt > 0L && now - it.trashedAt > maxAgeMillis }
            if (expired.isNotEmpty()) {
                val ids = expired.map { it.id }.toSet()
                expired.forEach { deleteNoteFiles(it.id) }
                _notes.update { current -> current.filterNot { it.id in ids } }
            }
        }
    }

    suspend fun addAttachment(noteId: String, name: String, mime: String, bytes: ByteArray): Attachment =
        withContext(Dispatchers.IO) {
            val dir = File(filesDir, noteId).apply { mkdirs() }
            val id = UUID.randomUUID().toString().take(8)
            val extension = name.substringAfterLast('.', "").take(8)
            val stored = if (extension.isEmpty()) "file-$id" else "file-$id.$extension"
            File(dir, stored).writeBytes(bytes)
            Attachment(
                id = id,
                name = name,
                mime = mime,
                stored = stored,
                size = bytes.size.toLong(),
            )
        }

    fun attachmentFile(noteId: String, attachment: Attachment): File =
        File(File(filesDir, noteId), attachment.stored)

    private fun deleteNoteFiles(id: String) {
        File(notesDir, "$id.json").delete()
        File(filesDir, id).deleteRecursively()
    }

    private fun writeAtomic(target: File, payload: String) {
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(payload)
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    private inline fun <T> readAll(dir: File, parse: (String) -> T): List<T> =
        dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.mapNotNull { file -> runCatching { parse(file.readText()) }.getOrNull() }
            ?: emptyList()

    companion object {
        private const val TRASH_MAX_AGE = 30L * 24 * 60 * 60 * 1000
    }
}
