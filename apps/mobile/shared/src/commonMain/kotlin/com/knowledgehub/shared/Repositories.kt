package com.knowledgehub.shared

import kotlin.coroutines.cancellation.CancellationException

interface SessionRepository {
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun register(credentials: Credentials): Session
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun login(credentials: Credentials): Session
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun me(): Session
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun logout()
}

interface NotesRepository {
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun notes(tagId: String? = null, offset: Int = 0, limit: Int = 20): NotePage
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun note(id: String): Note
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun createNote(content: CreateNote): Note
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun updateNote(id: String, content: UpdateNote): Note
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun deleteNote(id: String)
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun assignTags(id: String, tagIds: List<String>)
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun reindexNote(id: String)
}

interface TagsRepository {
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun tags(): List<Tag>
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun createTag(name: String): Tag
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun renameTag(id: String, name: String): Tag
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun deleteTag(id: String)
}

interface AskRepository {
    @Throws(ApiFailure::class, CancellationException::class)
    suspend fun ask(question: String): AskResult
}
