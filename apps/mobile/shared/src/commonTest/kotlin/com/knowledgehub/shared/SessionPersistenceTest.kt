package com.knowledgehub.shared

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

class SessionPersistenceTest {
    private val token = "A".repeat(43)
    private val csrf = "C".repeat(43)
    private val cookieHeader = "__Host-kh_session=$token"
    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }

    @Test
    fun restoreRefreshesCsrfAndLogoutRemovesSavedCookie() = runTest {
        val storage = FakeStorage()
        withApi(MockEngine {
            respond(sessionResponse(syntheticCsrf), headers = headersOf(HttpHeaders.SetCookie, syntheticCookie(token)))
        }, clock, storage) {
            it.login(Credentials("test@example.invalid", "synthetic-password"))
        }
        val record = assertNotNull(storage.saved)
        assertEquals(token, StoredSession.decode(record)?.token)
        assertFalse(record.contains(syntheticCsrf))
        assertFalse(record.contains("test@example.invalid"))

        var refreshAttempts = 0
        withApi(MockEngine { request ->
            assertEquals(cookieHeader, request.headers[HttpHeaders.Cookie])
            when (request.url.encodedPath) {
                "/api/v1/auth/me" -> {
                    assertNull(request.headers["X-CSRF-Token"])
                    if (++refreshAttempts == 1) throw IOException("Synthetic network loss")
                    respond(sessionResponse(csrf))
                }
                "/api/v1/auth/logout" -> {
                    assertEquals(csrf, request.headers["X-CSRF-Token"])
                    respond("", HttpStatusCode.NoContent)
                }
                else -> error("Unexpected path")
            }
        }, clock, storage) {
            assertFailsWith<ApiFailure.Network> { it.me() }
            assertFailsWith<ApiFailure.SessionRefreshRequired> { it.logout() }
            assertEquals(record, storage.saved)
            it.me()
            it.logout()
            assertNull(storage.saved)
        }
    }

    @Test
    fun rejectedRestoredCookieIsDeleted() = runTest {
        val storage = FakeStorage("$token\n${now.toEpochMilliseconds() + 1_000}")
        withApi(MockEngine { request ->
            assertEquals(cookieHeader, request.headers[HttpHeaders.Cookie])
            respond("", HttpStatusCode.Unauthorized)
        }, clock, storage) {
            assertEquals(401, assertFailsWith<ApiFailure.Http> { it.me() }.status)
            assertNull(storage.saved)
        }
    }

    @Test
    fun expiredAndMalformedRecordsAreClearedWithoutSendingCredentials() = runTest {
        for (record in listOf("$token\n${now.toEpochMilliseconds()}", "invalid-record")) {
            val storage = FakeStorage(record)
            withApi(MockEngine { request ->
                assertNull(request.headers[HttpHeaders.Cookie])
                respond("", HttpStatusCode.Unauthorized)
            }, clock, storage) {
                assertFailsWith<ApiFailure.Http> { it.me() }
                assertNull(storage.saved)
            }
        }
    }

    @Test
    fun storeFailureIsReportedWithoutSendingAnUnauthenticatedRestore() = runTest {
        val storage = FakeStorage().apply { failReads = true }
        withApi(MockEngine { error("No request expected") }, clock, storage) {
            assertFailsWith<ApiFailure.SessionStorage> { it.me() }
        }
    }

    private fun sessionResponse(csrfToken: String) =
        """{"user":{"id":"fixture","email":"test@example.invalid"},"csrfToken":"$csrfToken"}"""
}

private class FakeStorage(var saved: String? = null) : SessionStorage {
    var failReads = false

    override fun read(): String? {
        check(!failReads)
        return saved
    }

    override fun write(value: String) {
        saved = value
    }

    override fun clear() {
        saved = null
    }
}
