package com.knowledgehub.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Clock

class KtorApiTest {
    @Test
    fun retriesTransientReadsAndUsesServerPagination() = runTest {
        var attempts = 0
        withApi(MockEngine { request ->
            assertEquals("/api/v1/notes", request.url.encodedPath)
            assertEquals("synthetic-tag", request.url.parameters["tagId"])
            assertEquals("20", request.url.parameters["offset"])
            assertEquals("10", request.url.parameters["limit"])
            if (++attempts == 1) respond("", HttpStatusCode.ServiceUnavailable)
            else respond("""{"items":[],"nextOffset":30,"futureField":true}""")
        }) {
            assertEquals(30, it.notes("synthetic-tag", 20, 10).nextOffset)
            assertEquals(2, attempts)
        }
    }

    @Test
    fun writesAreNotRetriedAndExposeDocumentedError() = runTest {
        var attempts = 0
        withApi(MockEngine { request ->
            attempts++
            assertEquals("""{"body":""}""", request.body.toByteArray().decodeToString())
            respond(
                """{"code":"AI_UNAVAILABLE","message":"Try again later."}""",
                HttpStatusCode.ServiceUnavailable,
            )
        }) {
            val failure = assertFailsWith<ApiFailure.Http> { it.updateNote("synthetic-id", UpdateNote(body = "")) }
            assertEquals(503, failure.status)
            assertEquals("AI_UNAVAILABLE", failure.code)
            assertEquals("Try again later.", failure.message)
            assertEquals(1, attempts)
        }
    }

    @Test
    fun askDistinguishesAbstentionFromInvalidJson() = runTest {
        var response = """{"status":"insufficient_evidence","answer":null,"sources":[]}"""
        withApi(MockEngine { respond(response) }) {
            val result = assertIs<AskResult.InsufficientEvidence>(it.ask("Synthetic question?"))
            assertNull(result.answer)
            response = "{}"
            assertFailsWith<ApiFailure.InvalidResponse> { it.ask("Synthetic question?") }
        }
    }

    @Test
    fun redirectsAreReportedWithoutFollowingThem() = runTest {
        var attempts = 0
        withApi(MockEngine {
            attempts++
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://other.invalid"))
        }) {
            assertEquals(302, assertFailsWith<ApiFailure.Http> { it.me() }.status)
            assertEquals(1, attempts)
        }
    }

    @Test
    fun timeoutsAndNetworkErrorsAreDistinctAndAreNotRetried() = runTest {
        var attempts = 0
        withApi(MockEngine { request ->
            if (++attempts == 1) throw HttpRequestTimeoutException(request)
            throw IOException("Synthetic network failure")
        }) {
            assertFailsWith<ApiFailure.Timeout> { it.me() }
            assertFailsWith<ApiFailure.Network> { it.me() }
            assertEquals(2, attempts)
        }
    }
}

internal suspend fun withApi(
    engine: MockEngine,
    clock: Clock = Clock.System,
    storage: SessionStorage? = null,
    block: suspend (KtorApi) -> Unit,
) {
    val api = KtorApi(
        Url("https://knowledge.invalid"),
        "https://web.knowledge.invalid",
        HttpClient(engine) { configureApiClient() },
        clock,
        storage,
    )
    try {
        block(api)
    } finally {
        api.close()
        engine.close()
    }
}
