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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A point-in-time copy of a note, kept for the version history screen. */
data class NoteVersion(
    val savedAt: Long,
    val note: Note,
)

/**
 * File backed store: one JSON file per note under `notes/`, snapshots under
 * `versions/<noteId>/`, pictures under `images/<noteId>/`.
 *
 * Everything is local, so the app is fully usable offline and the data can be
 * copied out of the app directory at any time.
 */
class NoteRepository(root: File) {

    private val notesDir = File(root, "notes").apply { mkdirs() }
    private val versionsDir = File(root, "versions").apply { mkdirs() }
    private val imagesDir = File(root, "images").apply { mkdirs() }

    private val mutex = Mutex()

    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock { reloadLocked() }
    }

    /**
     * Puts a note into the in-memory list immediately, so the UI and the editor
     * never wait for the disk write. Uses an atomic update so it cannot lose a
     * concurrent change made by [upsert].
     */
    fun cache(note: Note) {
        _notes.update { current ->
            (current.filterNot { it.id == note.id } + note).sortedByDescending { it.updatedAt }
        }
    }

    suspend fun upsert(note: Note) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previous = _notes.value.firstOrNull { it.id == note.id }
            if (previous != null && previous.content != note.content && snapshotDue(note.id)) {
                writeVersionLocked(previous)
            }
            writeNoteLocked(note)
            replaceLocked(note)
        }
    }

    suspend fun setTrashed(id: String, trashed: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val note = _notes.value.firstOrNull { it.id == id } ?: return@withLock
            val updated = note.copy(
                trashed = trashed,
                trashedAt = if (trashed) System.currentTimeMillis() else 0L,
            )
            writeNoteLocked(updated)
            replaceLocked(updated)
        }
    }

    suspend fun setArchived(id: String, archived: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val note = _notes.value.firstOrNull { it.id == id } ?: return@withLock
            val updated = note.copy(archived = archived)
            writeNoteLocked(updated)
            replaceLocked(updated)
        }
    }

    suspend fun deleteForever(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            deleteFilesLocked(id)
            _notes.update { current -> current.filterNot { it.id == id } }
        }
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _notes.value.filter { it.trashed }.forEach { note -> deleteFilesLocked(note.id) }
            _notes.update { current -> current.filterNot { it.trashed } }
        }
    }

    /** Removes notes that have been sitting in the trash for longer than [maxAgeMillis]. */
    suspend fun purgeExpiredTrash(maxAgeMillis: Long = TRASH_MAX_AGE) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val expired = _notes.value.filter {
                it.trashed && it.trashedAt > 0L && now - it.trashedAt > maxAgeMillis
            }
            if (expired.isNotEmpty()) {
                expired.forEach { note -> deleteFilesLocked(note.id) }
                val expiredIds = expired.map { it.id }.toSet()
                _notes.update { current -> current.filterNot { it.id in expiredIds } }
            }
        }
    }

    /**
     * Deletes pictures that are no longer referenced by their note. A grace
     * period is kept so that undo and version restore still find their images.
     */
    suspend fun pruneOrphanImages(minAgeMillis: Long = ORPHAN_GRACE) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - minAgeMillis
        _notes.value.forEach { note ->
            val dir = File(imagesDir, note.id)
            val files = dir.listFiles() ?: return@forEach
            val referenced = IMAGE_REF.findAll(note.content).map { it.groupValues[1] }.toSet()
            files.forEach { file ->
                if (file.name !in referenced && file.lastModified() < cutoff) {
                    file.delete()
                }
            }
            if (dir.listFiles()?.isEmpty() == true) dir.delete()
        }
    }

    suspend fun versions(id: String): List<NoteVersion> = withContext(Dispatchers.IO) {
        File(versionsDir, id).listFiles()
            ?.mapNotNull { file ->
                runCatching {
                    NoteVersion(file.lastModified(), Note.fromJson(JSONObject(file.readText())))
                }.getOrNull()
            }
            ?.sortedByDescending { it.savedAt }
            ?: emptyList()
    }

    suspend fun restoreVersion(id: String, version: NoteVersion) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = _notes.value.firstOrNull { it.id == id } ?: return@withLock
            writeVersionLocked(current)
            val restored = current.copy(
                title = version.note.title,
                content = version.note.content,
                updatedAt = System.currentTimeMillis(),
            )
            writeNoteLocked(restored)
            replaceLocked(restored)
        }
    }

    suspend fun addImage(noteId: String, extension: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val dir = File(imagesDir, noteId).apply { mkdirs() }
            val name = "img-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(4)}.$extension"
            File(dir, name).writeBytes(bytes)
            name
        }

    fun imageFile(noteId: String, name: String): File = File(File(imagesDir, noteId), name)

    /**
     * Writes all live notes (markdown + attached pictures) into a single zip.
     * Each note gets its own folder so image links keep working after unzipping.
     */
    suspend fun writeBackup(target: File): File = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val usedNames = mutableSetOf<String>()
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            _notes.value.filterNot { it.trashed }.forEach { note ->
                var folder = note.displayTitle.replace(ILLEGAL_FILENAME, "_").take(60).ifBlank { "note" }
                if (!usedNames.add(folder)) {
                    folder = "$folder-${note.id.take(4)}"
                    usedNames.add(folder)
                }
                zip.putNextEntry(ZipEntry("$folder/$folder.md"))
                zip.write(markdownFor(note).toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                File(imagesDir, note.id).listFiles()?.forEach { image ->
                    zip.putNextEntry(ZipEntry("$folder/${image.name}"))
                    image.inputStream().use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        target
    }

    private fun markdownFor(note: Note): String = buildString {
        append("# ").append(note.displayTitle).append("\n\n")
        append(note.content)
        if (note.tags.isNotEmpty()) {
            append("\n\n---\n\n标签：")
            append(note.tags.joinToString(" ") { tag -> "#$tag" })
        }
        append("\n")
    }

    private fun reloadLocked() {
        val loaded = notesDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.mapNotNull { file ->
                runCatching { Note.fromJson(JSONObject(file.readText())) }.getOrNull()
            }
            ?.filter { it.id.isNotBlank() }
            ?: emptyList()
        _notes.value = loaded.sortedByDescending { it.updatedAt }
    }

    private fun writeNoteLocked(note: Note) {
        writeAtomic(File(notesDir, "${note.id}.json"), note.toJson().toString())
    }

    private fun writeAtomic(target: File, payload: String) {
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(payload)
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    private fun replaceLocked(note: Note) {
        _notes.update { current ->
            val list = current.toMutableList()
            val index = list.indexOfFirst { it.id == note.id }
            if (index >= 0) list[index] = note else list.add(note)
            list.sortedByDescending { it.updatedAt }
        }
    }

    private fun deleteFilesLocked(id: String) {
        File(notesDir, "$id.json").delete()
        File(versionsDir, id).deleteRecursively()
        File(imagesDir, id).deleteRecursively()
    }

    private fun snapshotDue(id: String): Boolean {
        val dir = File(versionsDir, id)
        val newest = dir.listFiles()?.maxOfOrNull { it.lastModified() } ?: 0L
        return System.currentTimeMillis() - newest > SNAPSHOT_INTERVAL
    }

    private fun writeVersionLocked(note: Note) {
        val dir = File(versionsDir, note.id).apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val target = File(dir, "$stamp-${UUID.randomUUID().toString().take(6)}.json")
        writeAtomic(target, note.toJson().toString())
        dir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_VERSIONS)
            ?.forEach { it.delete() }
    }

    companion object {
        private const val MAX_VERSIONS = 15
        private const val SNAPSHOT_INTERVAL = 5 * 60 * 1000L
        private const val TRASH_MAX_AGE = 30L * 24 * 60 * 60 * 1000
        private const val ORPHAN_GRACE = 24L * 60 * 60 * 1000
        private val ILLEGAL_FILENAME = Regex("[\\\\/:*?\"<>|\\s]+")
        private val IMAGE_REF = Regex("!\\[[^\\]]*]\\(([^)\\s]+)\\)")
    }
}
