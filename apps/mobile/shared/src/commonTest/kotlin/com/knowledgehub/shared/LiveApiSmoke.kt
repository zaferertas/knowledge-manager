package com.knowledgehub.shared

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal const val liveDeploymentOrigin = "https://native-smoke.example.invalid"

@OptIn(ExperimentalUuidApi::class)
internal suspend fun runLiveApiSmoke(
    endpoint: String,
    newClient: () -> HttpClient,
    newStorage: () -> SessionStorage,
) {
    val apiOrigin = Url(endpoint)
    val storage = newStorage()
    val credentials = Credentials("${Uuid.random()}@example.invalid", "synthetic native parity credential")

    try {
        val wrongOrigin = KtorApi(apiOrigin, "https://wrong-origin.example.invalid", newClient())
        try {
            val failure = assertFailsWith<ApiFailure.Http> { wrongOrigin.register(credentials) }
            assertEquals(403, failure.status)
            assertEquals("ORIGIN_FORBIDDEN", failure.code)
        } finally {
            wrongOrigin.close()
        }

        val initial = KtorApi(apiOrigin, liveDeploymentOrigin, newClient(), storage = storage)
        val userId: String
        val noteId: String
        try {
            val account = initial.register(credentials).user
            userId = account.id
            assertEquals(userId, initial.me().user.id)

            val saved = assertNotNull(StoredSession.decode(assertNotNull(storage.read())))
            val rawClient = newClient()
            try {
                val missingCsrf = rawClient.post("${endpoint.trimEnd('/')}/api/v1/auth/logout") {
                    header(HttpHeaders.Origin, liveDeploymentOrigin)
                    header(HttpHeaders.Cookie, "__Host-kh_session=${saved.token}")
                }
                assertEquals(403, missingCsrf.status.value)
                assertEquals("CSRF_INVALID", apiJson.decodeFromString<ErrorResponse>(missingCsrf.bodyAsText()).code)
            } finally {
                rawClient.close()
            }
            noteId = initial.createNote(CreateNote("Synthetic parity note")).id
            assertEquals(noteId, initial.notes().items.single().id)
            val tag = initial.createTag("Synthetic private tag")
            initial.assignTags(noteId, listOf(tag.id))
            val other = KtorApi(apiOrigin, liveDeploymentOrigin, newClient())
            try {
                other.register(Credentials("${Uuid.random()}@example.invalid", credentials.password))
                assertTrue(other.notes().items.isEmpty())
                assertTrue(other.tags().isEmpty())
                assertEquals(404, assertFailsWith<ApiFailure.Http> { other.note(noteId) }.status)
                assertEquals(404, assertFailsWith<ApiFailure.Http> { other.deleteNote(noteId) }.status)
                val otherNote = other.createNote(CreateNote("Second account note"))
                assertEquals(404, assertFailsWith<ApiFailure.Http> {
                    other.assignTags(otherNote.id, listOf(tag.id))
                }.status)
                assertTrue(other.note(otherNote.id).tagIds.isEmpty())
                other.logout()
            } finally {
                other.close()
            }
        } finally {
            initial.close()
        }

        val restored = KtorApi(apiOrigin, liveDeploymentOrigin, newClient(), storage = newStorage())
        val revokedRecord: String
        try {
            assertEquals(userId, restored.me().user.id)
            assertEquals("Synthetic parity note", restored.note(noteId).title)
            val edited = restored.updateNote(noteId, UpdateNote(body = "Synthetic parity content"))
            assertEquals("Synthetic parity content", edited.body)
            assertEquals(2, edited.contentRevision)
            restored.deleteNote(noteId)
            assertEquals(404, assertFailsWith<ApiFailure.Http> { restored.note(noteId) }.status)
            revokedRecord = assertNotNull(storage.read())
            restored.logout()
            assertTrue(storage.read() == null)
        } finally {
            restored.close()
        }

        val savedBeforeLogout = object : SessionStorage {
            var value: String? = revokedRecord
            override fun read(): String? = value
            override fun write(value: String) { this.value = value }
            override fun clear() { value = null }
        }
        val replay = KtorApi(apiOrigin, liveDeploymentOrigin, newClient(), storage = savedBeforeLogout)
        try {
            val failure = assertFailsWith<ApiFailure.Http> { replay.me() }
            assertEquals(401, failure.status)
            assertEquals("AUTH_REQUIRED", failure.code)
            assertTrue(savedBeforeLogout.read() == null)
            assertEquals(userId, replay.login(credentials).user.id)
            replay.logout()
        } finally {
            replay.close()
        }
    } finally {
        storage.clear()
    }
}
