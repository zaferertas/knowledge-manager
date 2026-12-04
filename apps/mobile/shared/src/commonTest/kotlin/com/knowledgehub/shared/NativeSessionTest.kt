package com.knowledgehub.shared

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class NativeSessionTest {
    private val credentials = Credentials("test@example.invalid", "synthetic-password")
    private val tokenHeader = "__Host-kh_session=$syntheticToken"
    private val origin = "https://web.knowledge.invalid"

    @Test
    fun sendsCookieOnlyAfterLoginAndCsrfOnlyOnWrites() = runTest {
        withApi(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/login" -> {
                    assertEquals(origin, request.headers[HttpHeaders.Origin])
                    assertNull(request.headers[HttpHeaders.Cookie])
                    assertNull(request.headers["X-CSRF-Token"])
                    respond(syntheticSession(), headers = headersOf(HttpHeaders.SetCookie, syntheticCookie()))
                }
                "/api/v1/auth/me" -> {
                    assertEquals(tokenHeader, request.headers[HttpHeaders.Cookie])
                    assertNull(request.headers["X-CSRF-Token"])
                    respond(syntheticSession())
                }
                "/api/v1/notes/synthetic-id" -> {
                    assertEquals("knowledge.invalid", request.url.host)
                    assertEquals("https", request.url.protocol.name)
                    assertEquals(tokenHeader, request.headers[HttpHeaders.Cookie])
                    assertEquals(origin, request.headers[HttpHeaders.Origin])
                    assertEquals(syntheticCsrf, request.headers["X-CSRF-Token"])
                    respond("", HttpStatusCode.NoContent)
                }
                else -> error("Unexpected path")
            }
        }) {
            it.login(credentials)
            assertEquals("test@example.invalid", it.me().user.email)
            it.deleteNote("synthetic-id")
        }
    }

    @Test
    fun failedLogoutKeepsSessionForRetryAndSuccessClearsIt() = runTest {
        var attempts = 0
        withApi(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/login" ->
                    respond(syntheticSession(), headers = headersOf(HttpHeaders.SetCookie, syntheticCookie()))
                "/api/v1/auth/logout" -> {
                    assertEquals(tokenHeader, request.headers[HttpHeaders.Cookie])
                    assertEquals(syntheticCsrf, request.headers["X-CSRF-Token"])
                    if (++attempts == 1) throw IOException("Synthetic connection loss")
                    respond("", HttpStatusCode.NoContent)
                }
                else -> {
                    assertNull(request.headers[HttpHeaders.Cookie])
                    respond("", HttpStatusCode.Unauthorized)
                }
            }
        }) {
            it.login(credentials)
            assertFailsWith<ApiFailure.Network> { it.logout() }
            it.logout()
            assertEquals(2, attempts)
            assertEquals(401, assertFailsWith<ApiFailure.Http> { it.me() }.status)
        }
    }

    @Test
    fun rejectsCookiesOutsideTheSecureHostOnlyContract() = runTest {
        val cookies = listOf(
            syntheticCookie() + "; Domain=knowledge.invalid",
            syntheticCookie().replace("; Secure", ""),
            syntheticCookie().replace("Path=/", "Path=/api"),
            syntheticCookie().replace("Max-Age=60", "Max-Age=0"),
        )
        for (cookie in cookies) {
            withApi(MockEngine { request ->
                if (request.url.encodedPath.endsWith("/login")) {
                    respond(syntheticSession(), headers = headersOf(HttpHeaders.SetCookie, cookie))
                } else {
                    assertNull(request.headers[HttpHeaders.Cookie])
                    respond("", HttpStatusCode.Unauthorized)
                }
            }) {
                assertFailsWith<ApiFailure.InvalidResponse> { it.login(credentials) }
                assertFailsWith<ApiFailure.Http> { it.me() }
            }
        }
    }

    @Test
    fun clearsExpiredAndRevokedCookies() = runTest {
        var now = Instant.parse("2026-01-01T00:00:00Z")
        var expectedCookie: String? = null
        withApi(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/login")) {
                respond(syntheticSession(), headers = headersOf(HttpHeaders.SetCookie, syntheticCookie()))
            } else {
                assertEquals(expectedCookie, request.headers[HttpHeaders.Cookie])
                respond("""{"code":"AUTH_REQUIRED","message":"Sign in to continue."}""", HttpStatusCode.Unauthorized)
            }
        }, clock = object : Clock {
            override fun now() = now
        }) {
            it.login(credentials)
            now += 60.seconds
            assertFailsWith<ApiFailure.Http> { it.me() }
            it.login(credentials)
            expectedCookie = tokenHeader
            assertFailsWith<ApiFailure.Http> { it.me() }
            expectedCookie = null
            assertFailsWith<ApiFailure.Http> { it.me() }
        }
    }

    @Test
    fun delayedUnauthorizedResponseCannotClearReplacementSession() = runTest {
        val notesStarted = CompletableDeferred<Unit>()
        val releaseNotes = CompletableDeferred<Unit>()
        val replacement = "Z".repeat(43)
        var logins = 0
        withApi(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/login" -> {
                    val token = if (++logins == 1) syntheticToken else replacement
                    respond(syntheticSession(), headers = headersOf(HttpHeaders.SetCookie, syntheticCookie(token)))
                }
                "/api/v1/notes" -> {
                    assertEquals(tokenHeader, request.headers[HttpHeaders.Cookie])
                    notesStarted.complete(Unit)
                    releaseNotes.await()
                    respond("", HttpStatusCode.Unauthorized)
                }
                else -> {
                    assertEquals("__Host-kh_session=$replacement", request.headers[HttpHeaders.Cookie])
                    respond(syntheticSession())
                }
            }
        }) {
            it.login(credentials)
            val olderRequest = async { assertFailsWith<ApiFailure.Http> { it.notes() } }
            notesStarted.await()
            it.login(credentials)
            releaseNotes.complete(Unit)
            olderRequest.await()
            it.me()
        }
    }
}

private val syntheticToken = "A".repeat(43)
internal val syntheticCsrf = "B".repeat(43)
internal fun syntheticCookie(token: String = syntheticToken) =
    "__Host-kh_session=$token; Path=/; HttpOnly; SameSite=Lax; Max-Age=60; Secure"

private fun syntheticSession() =
    """{"user":{"id":"synthetic-account","email":"test@example.invalid"},"csrfToken":"$syntheticCsrf"}"""
