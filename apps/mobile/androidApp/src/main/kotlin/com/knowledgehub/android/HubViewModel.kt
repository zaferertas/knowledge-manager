package com.knowledgehub.android

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.knowledgehub.shared.Account
import com.knowledgehub.shared.ApiFailure
import com.knowledgehub.shared.AskResult
import com.knowledgehub.shared.CreateNote
import com.knowledgehub.shared.Credentials
import com.knowledgehub.shared.KtorApi
import com.knowledgehub.shared.Note
import com.knowledgehub.shared.Tag
import com.knowledgehub.shared.UpdateNote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface Screen : NavKey {
    data object Notes : Screen
    data class Detail(val id: String) : Screen
    data class Editor(val id: String?) : Screen
    data object Tags : Screen
    data object Ask : Screen
}

internal data class Draft(val title: String = "", val body: String = "")

internal data class HubState(
    val restoring: Boolean = true,
    val account: Account? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val stack: List<Screen> = listOf(Screen.Notes),
    val notes: List<Note> = emptyList(),
    val nextOffset: Int? = null,
    val tagFilter: String? = null,
    val tags: List<Tag> = emptyList(),
    val detail: Note? = null,
    val draft: Draft = Draft(),
    val tagEditorId: String? = null,
    val tagName: String = "",
    val question: String = "",
    val answer: AskResult? = null,
)

internal class HubViewModel(private val api: KtorApi?) : ViewModel() {
    private val mutableState = MutableStateFlow(HubState())
    val state = mutableState.asStateFlow()

    init {
        restore()
    }

    private fun update(transform: (HubState) -> HubState) = mutableState.update(transform)

    private fun request(onUnauthorized: (() -> Unit)? = null, block: suspend KtorApi.() -> Unit) {
        if (state.value.busy) return
        val client = api
        if (client == null) {
            update { it.copy(restoring = false, error = "Configure an HTTPS server before signing in.") }
            return
        }
        update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                client.block()
            } catch (failure: ApiFailure) {
                if (failure is ApiFailure.Http && failure.status == 401 && onUnauthorized != null) {
                    onUnauthorized()
                } else {
                    update { it.copy(error = failure.message ?: "The request failed.") }
                }
            } finally {
                update { it.copy(busy = false) }
            }
        }
    }

    private fun signedIn(block: suspend KtorApi.() -> Unit) {
        if (state.value.account == null) return
        request(onUnauthorized = {
            update { HubState(restoring = false, error = "Your session ended. Sign in again.") }
        }, block = block)
    }

    fun restore() = request(onUnauthorized = {
        update { HubState(restoring = false) }
    }) {
        val account = me().user
        update { HubState(account = account, restoring = false, busy = true) }
        loadNotes()
    }

    fun authenticate(email: String, password: String, register: Boolean) = request {
        val credentials = Credentials(email.trim(), password)
        val session = if (register) register(credentials) else login(credentials)
        update { HubState(account = session.user, restoring = false, busy = true) }
        loadNotes()
    }

    fun logout() = signedIn {
        this.logout()
        update { HubState(restoring = false) }
    }

    private suspend fun KtorApi.loadNotes(offset: Int = 0) {
        if (offset == 0) {
            val availableTags = tags()
            update { current ->
                current.copy(
                    tags = availableTags,
                    tagFilter = current.tagFilter?.takeIf { id -> availableTags.any { it.id == id } },
                )
            }
        }
        val page = notes(tagId = state.value.tagFilter, offset = offset)
        update {
            val items = if (offset == 0) page.items else (it.notes + page.items).distinctBy(Note::id)
            it.copy(notes = items, nextOffset = page.nextOffset)
        }
    }

    fun refreshNotes() = signedIn { loadNotes() }

    fun loadMore() {
        val offset = state.value.nextOffset ?: return
        signedIn { loadNotes(offset) }
    }

    fun filter(tagId: String?) = signedIn {
        update { it.copy(tagFilter = tagId, notes = emptyList(), nextOffset = null) }
        loadNotes()
    }

    private fun push(screen: Screen) {
        update { it.copy(stack = it.stack + screen, error = null) }
    }

    private fun pop() {
        update { it.copy(stack = it.stack.dropLast(1), error = null) }
    }

    fun back() {
        val current = state.value
        if (current.busy || current.stack.size == 1) return
        pop()
        if (state.value.stack.last() == Screen.Notes) refreshNotes()
    }

    fun openNote(id: String) = signedIn {
        update { it.copy(detail = null) }
        push(Screen.Detail(id))
        loadDetail(id)
    }

    private suspend fun KtorApi.loadDetail(id: String) {
        val note = note(id)
        update { it.copy(detail = note) }
    }

    fun refreshDetail(id: String) = signedIn { loadDetail(id) }

    fun openEditor(note: Note?) {
        if (state.value.busy) return
        update { it.copy(draft = note?.let { Draft(it.title, it.body) } ?: Draft()) }
        push(Screen.Editor(note?.id))
    }

    fun editDraft(draft: Draft) = update { it.copy(draft = draft) }

    fun saveNote(id: String?) = signedIn {
        val draft = state.value.draft
        val note = if (id == null) {
            createNote(CreateNote(draft.title, draft.body))
        } else {
            updateNote(id, UpdateNote(draft.title, draft.body))
        }
        update {
            val stack = it.stack.dropLast(1)
            it.copy(
                detail = note,
                draft = Draft(),
                stack = if (id == null) stack + Screen.Detail(note.id) else stack,
            )
        }
    }

    fun delete(id: String) = signedIn {
        deleteNote(id)
        update { it.copy(detail = null) }
        pop()
        if (state.value.stack.last() == Screen.Notes) loadNotes()
    }

    fun assign(id: String, tagIds: List<String>) = signedIn {
        assignTags(id, tagIds)
        loadDetail(id)
    }

    fun reindex(id: String) = signedIn {
        reindexNote(id)
        loadDetail(id)
    }

    fun openTags() = signedIn {
        editTag(null)
        push(Screen.Tags)
        loadTags()
    }

    private suspend fun KtorApi.loadTags() {
        val availableTags = tags()
        update { it.copy(tags = availableTags) }
    }

    fun refreshTags() = signedIn { loadTags() }

    fun editTag(tag: Tag?) = update {
        it.copy(tagEditorId = tag?.id, tagName = tag?.name.orEmpty())
    }

    fun changeTagName(name: String) = update { it.copy(tagName = name) }

    fun saveTag() = signedIn {
        val current = state.value
        val id = current.tagEditorId
        val name = current.tagName.trim()
        val tag = if (id == null) createTag(name) else renameTag(id, name)
        update {
            it.copy(
                tags = (it.tags.filterNot { existing -> existing.id == tag.id } + tag).sortedBy(Tag::name),
                tagEditorId = null,
                tagName = "",
            )
        }
    }

    fun removeTag(id: String) = signedIn {
        deleteTag(id)
        update { it.copy(tags = it.tags.filterNot { tag -> tag.id == id }) }
        if (state.value.tagEditorId == id) editTag(null)
    }

    fun openAsk() {
        if (state.value.busy) return
        update { it.copy(question = "", answer = null) }
        push(Screen.Ask)
    }

    fun editQuestion(question: String) = update { it.copy(question = question, answer = null) }

    fun submitQuestion() = signedIn {
        update { it.copy(answer = null) }
        val result = ask(state.value.question.trim())
        update { it.copy(answer = result) }
    }

    override fun onCleared() {
        api?.close()
    }
}
