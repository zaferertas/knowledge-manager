package com.knowledgehub.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
class Credentials(val email: String, val password: String)

@Serializable
class Account(val id: String, val email: String)

@Serializable
class Session(val user: Account, val csrfToken: String)

@Serializable
class CreateNote(val title: String, val body: String = "")

@Serializable
class UpdateNote(val title: String? = null, val body: String? = null)

@Serializable
class Note(
    val id: String,
    val title: String,
    val body: String,
    val tagIds: List<String>,
    val contentRevision: Int,
    val indexingStatus: IndexingStatus,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
enum class IndexingStatus {
    @SerialName("pending") Pending,
    @SerialName("ready") Ready,
    @SerialName("failed") Failed,
}

@Serializable
class NotePage(val items: List<Note>, val nextOffset: Int?)

@Serializable
class Tag(val id: String, val name: String, val createdAt: String)

@Serializable
class AskSource(val noteId: String, val title: String, val excerpt: String)

@Serializable
sealed interface AskResult {
    @Serializable
    @SerialName("answered")
    class Answered(val answer: String, val sources: List<AskSource>) : AskResult

    @Serializable
    @SerialName("insufficient_evidence")
    class InsufficientEvidence(val answer: Nothing?, val sources: List<AskSource>) : AskResult
}

@Serializable
internal class ErrorResponse(val code: String, val message: String)

@Serializable
internal class ReplaceTags(val tagIds: List<String>)

@Serializable
internal class TagInput(val name: String)

@Serializable
internal class AskQuestion(val question: String)
