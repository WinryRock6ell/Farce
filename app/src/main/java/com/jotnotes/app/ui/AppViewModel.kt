package com.jotnotes.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jotnotes.app.data.Note
import com.jotnotes.app.data.NoteRepository
import com.jotnotes.app.data.NoteVersion
import com.jotnotes.app.data.SettingsStore
import com.jotnotes.app.util.toggleTodoLine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed interface Screen {
    data object Notes : Screen
    data class Editor(val noteId: String) : Screen
    data object Search : Screen
    data object Todos : Screen
    data object Trash : Screen
    data object Settings : Screen
    data class History(val noteId: String) : Screen
}

/** A transient message; [actionLabel] turns it into a snackbar with an action. */
data class AppMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = NoteRepository(File(application.filesDir, "jot"))

    val settings = SettingsStore(application)
    val notes: StateFlow<List<Note>> = repo.notes

    var screen by mutableStateOf<Screen>(Screen.Notes)
        private set

    private val backStack = ArrayDeque<Screen>()

    private val _messages = MutableSharedFlow<AppMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<AppMessage> = _messages

    init {
        viewModelScope.launch {
            repo.load()
            repo.purgeExpiredTrash()
            repo.pruneOrphanImages()
        }
    }

    // --- messages -----------------------------------------------------------

    fun notify(text: String) {
        _messages.tryEmit(AppMessage(text))
    }

    private fun notifyUndo(text: String, onUndo: () -> Unit) {
        _messages.tryEmit(AppMessage(text, actionLabel = "撤销", onAction = onUndo))
    }

    // --- navigation ---------------------------------------------------------

    private fun navigate(target: Screen) {
        if (screen == target) return
        backStack.addLast(screen)
        if (backStack.size > MAX_BACK_STACK) backStack.removeFirst()
        screen = target
    }

    fun goBack() {
        screen = if (backStack.isEmpty()) Screen.Notes else backStack.removeLast()
    }

    fun openNotes() {
        if (screen != Screen.Notes) {
            backStack.clear()
            screen = Screen.Notes
        }
    }

    fun openNote(noteId: String) {
        navigate(Screen.Editor(noteId))
    }

    fun openSearch() {
        navigate(Screen.Search)
    }

    fun openTodos() {
        navigate(Screen.Todos)
    }

    fun openSettings() {
        navigate(Screen.Settings)
    }

    fun openTrash() {
        navigate(Screen.Trash)
    }

    fun openHistory(noteId: String) {
        navigate(Screen.History(noteId))
    }

    // --- notes --------------------------------------------------------------

    fun note(id: String): Note? = notes.value.firstOrNull { it.id == id }

    fun newNote() {
        createNote("")
    }

    /** Turns text shared from another app into a new note. */
    fun captureShared(text: String?) {
        val body = text?.trim().orEmpty()
        if (body.isEmpty()) return
        createNote(body)
    }

    private fun createNote(content: String) {
        val now = System.currentTimeMillis()
        val note = Note(
            id = UUID.randomUUID().toString(),
            content = content,
            createdAt = now,
            updatedAt = now,
        )
        repo.cache(note)
        viewModelScope.launch { repo.upsert(note) }
        navigate(Screen.Editor(note.id))
    }

    /**
     * Removes a note the user left empty. Only notes that were never saved with
     * content (createdAt == updatedAt) are dropped, so an old empty note is safe.
     */
    fun deleteIfEmpty(id: String) {
        val current = note(id) ?: return
        if (current.createdAt == current.updatedAt && current.title.isBlank() && current.content.isBlank()) {
            viewModelScope.launch { repo.deleteForever(id) }
        }
    }

    fun saveNote(id: String, title: String, content: String) {
        val current = note(id) ?: return
        if (current.title == title && current.content == content) return
        viewModelScope.launch {
            repo.upsert(current.copy(title = title, content = content, updatedAt = System.currentTimeMillis()))
        }
    }

    fun togglePin(id: String) = update(id) { it.copy(pinned = !it.pinned) }

    fun toggleFavorite(id: String) = update(id) { it.copy(favorite = !it.favorite) }

    fun updateTags(id: String, tags: List<String>) = update(id) { it.copy(tags = tags) }

    fun setArchived(ids: List<String>, archived: Boolean) {
        if (ids.isEmpty()) return
        ids.forEach { id -> note(id)?.let { repo.cache(it.copy(archived = archived)) } }
        viewModelScope.launch {
            ids.forEach { repo.setArchived(it, archived) }
            notify(if (archived) "已归档" else "已移出归档")
        }
    }

    /** Adds one tag to several notes; notes that already have it are skipped. */
    fun addTag(ids: List<String>, rawTag: String) {
        val tag = rawTag.trim().removePrefix("#")
        if (tag.isEmpty() || ids.isEmpty()) return
        val updated = ids.mapNotNull { id ->
            val current = note(id) ?: return@mapNotNull null
            if (current.tags.any { it.equals(tag, ignoreCase = true) }) null
            else current.copy(tags = current.tags + tag)
        }
        if (updated.isEmpty()) {
            notify("这些笔记已经有 #$tag 了")
            return
        }
        updated.forEach { repo.cache(it) }
        viewModelScope.launch {
            updated.forEach { repo.upsert(it) }
            notify("已为 ${updated.size} 条笔记添加 #$tag")
        }
    }

    fun toggleTodo(noteId: String, line: Int) {
        val current = note(noteId) ?: return
        val lines = current.content.split("\n").toMutableList()
        if (line !in lines.indices) return
        lines[line] = toggleTodoLine(lines[line]) ?: return
        val updated = current.copy(
            content = lines.joinToString("\n"),
            updatedAt = System.currentTimeMillis(),
        )
        repo.cache(updated)
        viewModelScope.launch { repo.upsert(updated) }
    }

    fun trash(ids: List<String>) {
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        ids.forEach { id -> note(id)?.let { repo.cache(it.copy(trashed = true, trashedAt = now)) } }
        viewModelScope.launch {
            ids.forEach { repo.setTrashed(it, true) }
            notifyUndo(if (ids.size == 1) "已移入回收站" else "已删除 ${ids.size} 条笔记") { restore(ids) }
        }
    }

    fun restore(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.forEach { id -> note(id)?.let { repo.cache(it.copy(trashed = false, trashedAt = 0L)) } }
        viewModelScope.launch {
            ids.forEach { repo.setTrashed(it, false) }
            notify(if (ids.size == 1) "已恢复" else "已恢复 ${ids.size} 条笔记")
        }
    }

    fun deleteForever(id: String) {
        viewModelScope.launch {
            repo.deleteForever(id)
            notify("已彻底删除")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repo.emptyTrash()
            notify("回收站已清空")
        }
    }

    fun restoreVersion(id: String, version: NoteVersion) {
        viewModelScope.launch {
            repo.restoreVersion(id, version)
            notify("已恢复到该版本")
        }
    }

    suspend fun versions(id: String): List<NoteVersion> = repo.versions(id)

    // --- images / export ----------------------------------------------------

    fun addImage(noteId: String, bytes: ByteArray, extension: String, onSaved: (String) -> Unit) {
        viewModelScope.launch { onSaved(repo.addImage(noteId, extension, bytes)) }
    }

    fun imageFile(noteId: String, name: String): File = repo.imageFile(noteId, name)

    fun createBackup(onReady: (File) -> Unit) {
        viewModelScope.launch {
            val target = File(getApplication<Application>().cacheDir, "exports/简记导出.zip")
            runCatching { repo.writeBackup(target) }
                .onSuccess { onReady(it) }
                .onFailure { notify("导出失败") }
        }
    }

    private fun update(id: String, transform: (Note) -> Note) {
        val current = note(id) ?: return
        viewModelScope.launch { repo.upsert(transform(current)) }
    }

    companion object {
        private const val MAX_BACK_STACK = 10
    }
}
