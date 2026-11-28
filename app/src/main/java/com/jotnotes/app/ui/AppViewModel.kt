package com.jotnotes.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jotnotes.app.data.Attachment
import com.jotnotes.app.data.Note
import com.jotnotes.app.data.NoteBlock
import com.jotnotes.app.data.Notebook
import com.jotnotes.app.data.SettingsStore
import com.jotnotes.app.data.Store
import com.jotnotes.app.util.PdfExport
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed interface Screen {
    data object Home : Screen
    data class Notebook(val id: String) : Screen
    data class Editor(val noteId: String) : Screen
    data object Search : Screen
    data object Trash : Screen
    data object Settings : Screen
}

data class AppMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val store = Store(File(application.filesDir, "farce"))

    val settings = SettingsStore(application)
    val notes: StateFlow<List<Note>> = store.notes
    val notebooks: StateFlow<List<Notebook>> = store.notebooks

    var screen by mutableStateOf<Screen>(Screen.Home)
        private set

    private val backStack = ArrayDeque<Screen>()

    private val _messages = MutableSharedFlow<AppMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<AppMessage> = _messages

    init {
        viewModelScope.launch {
            store.load()
            if (store.notebooks.value.isEmpty()) {
                store.upsertNotebook(Notebook(id = UUID.randomUUID().toString(), name = DEFAULT_NOTEBOOK))
            }
            store.purgeExpiredTrash()
        }
    }

    // --- navigation ---------------------------------------------------------

    private fun navigate(target: Screen) {
        if (screen == target) return
        backStack.addLast(screen)
        if (backStack.size > 12) backStack.removeFirst()
        screen = target
    }

    fun goBack() {
        screen = if (backStack.isEmpty()) Screen.Home else backStack.removeLast()
    }

    fun openHome() {
        backStack.clear()
        screen = Screen.Home
    }

    fun openNotebook(id: String) = navigate(Screen.Notebook(id))
    fun openEditor(id: String) = navigate(Screen.Editor(id))
    fun openSearch() = navigate(Screen.Search)
    fun openTrash() = navigate(Screen.Trash)
    fun openSettings() = navigate(Screen.Settings)

    // --- model access -------------------------------------------------------

    fun note(id: String): Note? = notes.value.firstOrNull { it.id == id }
    fun notebook(id: String): Notebook? = notebooks.value.firstOrNull { it.id == id }
    fun notesIn(notebookId: String): List<Note> =
        notes.value.filter { it.notebookId == notebookId && !it.trashed }

    fun noteCount(notebookId: String): Int = notesIn(notebookId).size

    fun recentNotes(limit: Int = 8): List<Note> =
        notes.value.filterNot { it.trashed }.sortedByDescending { it.updatedAt }.take(limit)

    private fun ensureNotebook(): Notebook {
        notebooks.value.firstOrNull()?.let { return it }
        val notebook = Notebook(id = UUID.randomUUID().toString(), name = DEFAULT_NOTEBOOK)
        store.cacheNotebook(notebook)
        viewModelScope.launch { store.upsertNotebook(notebook) }
        return notebook
    }

    // --- notes --------------------------------------------------------------

    fun newNote(notebookId: String?): String {
        val target = notebookId?.let { notebook(it) } ?: ensureNotebook()
        val now = System.currentTimeMillis()
        val note = Note(
            id = UUID.randomUUID().toString(),
            notebookId = target.id,
            blocks = listOf(NoteBlock(id = UUID.randomUUID().toString())),
            createdAt = now,
            updatedAt = now,
        )
        store.cacheNote(note)
        viewModelScope.launch { store.upsertNote(note) }
        return note.id
    }

    fun persist(note: Note) {
        store.cacheNote(note)
        viewModelScope.launch { store.upsertNote(note) }
    }

    fun setPalette(note: Note, index: Int) {
        persist(note.copy(palette = index))
    }

    fun deleteNote(id: String) {
        val note = note(id) ?: return
        store.cacheNote(note.copy(trashed = true, trashedAt = System.currentTimeMillis()))
        viewModelScope.launch {
            store.setTrashed(id, true)
            _messages.tryEmit(
                AppMessage("已移到回收站", actionLabel = "撤销") {
                    store.cacheNote(note)
                    viewModelScope.launch { store.setTrashed(id, false) }
                },
            )
        }
    }

    fun restore(id: String) {
        val note = note(id) ?: return
        store.cacheNote(note.copy(trashed = false, trashedAt = 0L))
        viewModelScope.launch {
            store.setTrashed(id, false)
            notify("已恢复")
        }
    }

    fun deleteForever(id: String) {
        viewModelScope.launch {
            store.deleteForever(id)
            notify("已彻底删除")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            store.emptyTrash()
            notify("回收站已清空")
        }
    }

    // --- notebooks ----------------------------------------------------------

    fun newNotebook(name: String): Notebook {
        val notebook = Notebook(id = UUID.randomUUID().toString(), name = name.trim().ifEmpty { "新笔记本" })
        store.cacheNotebook(notebook)
        viewModelScope.launch { store.upsertNotebook(notebook) }
        return notebook
    }

    fun renameNotebook(id: String, name: String) {
        val notebook = notebook(id) ?: return
        val updated = notebook.copy(name = name.trim().ifEmpty { notebook.name })
        store.cacheNotebook(updated)
        viewModelScope.launch { store.upsertNotebook(updated) }
    }

    fun deleteNotebook(id: String) {
        viewModelScope.launch {
            store.deleteNotebook(id)
            if ((screen as? Screen.Notebook)?.id == id) goBack()
            notify("笔记本已删除")
        }
    }

    // --- attachments --------------------------------------------------------

    fun addAttachment(
        noteId: String,
        name: String,
        mime: String,
        bytes: ByteArray,
        onAdded: (Attachment) -> Unit,
    ) {
        viewModelScope.launch {
            val attachment = store.addAttachment(noteId, name, mime, bytes)
            onAdded(attachment)
        }
    }

    fun attachmentFile(noteId: String, attachment: Attachment): File =
        store.attachmentFile(noteId, attachment)

    fun removeAttachment(note: Note, attachment: Attachment) {
        store.deleteAttachmentFile(note.id, attachment)
        persist(note.copy(attachments = note.attachments.filterNot { it.id == attachment.id }))
    }

    fun exportPdf(note: Note, notebookName: String, onReady: (File) -> Unit) {
        viewModelScope.launch {
            runCatching {
                PdfExport.export(getApplication(), note, notebookName) { attachment ->
                    store.attachmentFile(note.id, attachment)
                }
            }
                .onSuccess(onReady)
                .onFailure { notify("导出 PDF 失败") }
        }
    }

    fun deleteAttachmentFile(noteId: String, attachment: Attachment) {
        store.deleteAttachmentFile(noteId, attachment)
    }

    // --- misc ---------------------------------------------------------------

    fun captureShared(text: String?) {
        val body = text?.trim().orEmpty()
        if (body.isEmpty()) return
        val notebook = ensureNotebook()
        val now = System.currentTimeMillis()
        val note = Note(
            id = UUID.randomUUID().toString(),
            notebookId = notebook.id,
            blocks = listOf(NoteBlock(id = UUID.randomUUID().toString(), text = body)),
            createdAt = now,
            updatedAt = now,
        )
        store.cacheNote(note)
        viewModelScope.launch { store.upsertNote(note) }
        navigate(Screen.Editor(note.id))
    }

    fun notify(text: String) {
        _messages.tryEmit(AppMessage(text))
    }

    companion object {
        private const val DEFAULT_NOTEBOOK = "我的笔记"
    }
}
