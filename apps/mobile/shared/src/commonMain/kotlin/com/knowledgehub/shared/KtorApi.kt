package com.knowledgehub.shared

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.accept
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parseServerSetCookieHeader
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

class KtorApi internal constructor(
    private val baseUrl: Url,
    private val deploymentOrigin: String,
    private val client: HttpClient,
    private val clock: Clock = Clock.System,
    storage: SessionStorage? = null,
) :
    SessionRepository, NotesRepository, TagsRepository, AskRepository {

    constructor(apiOrigin: String, deploymentOrigin: String) :
        this(Url(apiOrigin), deploymentOrigin, createPlatformApiClient())

    private val sessionState = SessionState(storage, clock)
    private val sessionChanges = Mutex()

    init {
        requireHttpsOrigin(baseUrl)
        val origin = Url(deploymentOrigin)
        requireHttpsOrigin(origin)
        require(origin.toString().removeSuffix("/") == deploymentOrigin)
    }

    fun close() = client.close()

    override suspend fun register(credentials: Credentials): Session =
        startSession("register", credentials)

    override suspend fun login(credentials: Credentials): Session =
        startSession("login", credentials)

    override suspend fun me(): Session = sessionChanges.withLock {
        val restored = sessionState.restore()
        val session: Session = receive(HttpMethod.Get, "auth", "me")
        if (!sessionToken.matches(session.csrfToken)) throw ApiFailure.InvalidResponse()
        restored?.let { sessionState.refresh(it, session.csrfToken) }
        session
    }

    override suspend fun logout() = sessionChanges.withLock {
        val session = sessionState.current()
        send(HttpMethod.Post, "auth", "logout")
        session?.let { sessionState.clear(it) }
        Unit
    }

    private suspend fun startSession(route: String, credentials: Credentials): Session = sessionChanges.withLock {
        val response = send(HttpMethod.Post, "auth", route, useSession = false) { jsonBody(credentials) }
        val session = decode<Session>(response)
        val cookie = try {
            response.headers.getAll(HttpHeaders.SetCookie).orEmpty().map(::parseServerSetCookieHeader)
                .singleOrNull { it.name == sessionCookieName }
        } catch (_: IllegalArgumentException) {
            null
        } ?: throw ApiFailure.InvalidResponse()
        val maxAge = cookie.maxAge ?: throw ApiFailure.InvalidResponse()
        if (!cookie.secure || cookie.domain != null || cookie.path != "/" || maxAge <= 0 ||
            !sessionToken.matches(cookie.value) || !sessionToken.matches(session.csrfToken)
        ) {
            throw ApiFailure.InvalidResponse()
        }
        sessionState.start(StoredSession(cookie.value, clock.now() + maxAge.seconds), session.csrfToken)
        session
    }

    override suspend fun notes(tagId: String?, offset: Int, limit: Int): NotePage {
        require(offset in 0..2_147_483_547 && limit in 1..100)
        return receive(HttpMethod.Get, "notes") {
            parameter("tagId", tagId)
            parameter("offset", offset)
            parameter("limit", limit)
        }
    }

    override suspend fun note(id: String): Note = receive(HttpMethod.Get, "notes", id)

    override suspend fun createNote(content: CreateNote): Note =
        receive(HttpMethod.Post, "notes") { jsonBody(content) }

    override suspend fun updateNote(id: String, content: UpdateNote): Note =
        receive(HttpMethod.Patch, "notes", id) { jsonBody(content) }

    override suspend fun deleteNote(id: String) {
        send(HttpMethod.Delete, "notes", id)
    }

    override suspend fun assignTags(id: String, tagIds: List<String>) {
        send(HttpMethod.Put, "notes", id, "tags") { jsonBody(ReplaceTags(tagIds)) }
    }

    override suspend fun reindexNote(id: String) {
        send(HttpMethod.Post, "notes", id, "reindex")
    }

    override suspend fun tags(): List<Tag> = receive(HttpMethod.Get, "tags")

    override suspend fun createTag(name: String): Tag =
        receive(HttpMethod.Post, "tags") { jsonBody(TagInput(name)) }

    override suspend fun renameTag(id: String, name: String): Tag =
        receive(HttpMethod.Patch, "tags", id) { jsonBody(TagInput(name)) }

    override suspend fun deleteTag(id: String) {
        send(HttpMethod.Delete, "tags", id)
    }

    override suspend fun ask(question: String): AskResult =
        receive(HttpMethod.Post, "ask") {
            timeout { requestTimeoutMillis = 160_000 }
            jsonBody(AskQuestion(question))
        }

    private suspend inline fun <reified T> receive(
        method: HttpMethod,
        vararg segments: String,
        noinline configure: HttpRequestBuilder.() -> Unit = {},
    ): T = decode(send(method, *segments, configure = configure))

    private suspend inline fun <reified T> decode(response: HttpResponse): T = try {
        apiJson.decodeFromString(response.bodyAsText())
    } catch (_: SerializationException) {
        throw ApiFailure.InvalidResponse()
    } catch (_: HttpRequestTimeoutException) {
        throw ApiFailure.Timeout()
    } catch (_: IOException) {
        throw ApiFailure.Network()
    }

    private suspend fun send(
        verb: HttpMethod,
        vararg segments: String,
        useSession: Boolean = true,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse = try {
        require(segments.none { it.isEmpty() || it == "." || it == ".." })
        val session = if (useSession) sessionState.current() else null
        if (verb != HttpMethod.Get && session != null && session.csrfToken == null) {
            throw ApiFailure.SessionRefreshRequired()
        }
        val response = client.request(baseUrl) {
            method = verb
            url {
                appendPathSegments(ApiContract.basePath.trim('/').split('/'))
                appendPathSegments(segments.toList(), encodeSlash = true)
            }
            accept(ContentType.Application.Json)
            session?.let { header(HttpHeaders.Cookie, "$sessionCookieName=${it.credential.token}") }
            if (verb != HttpMethod.Get) {
                header(HttpHeaders.Origin, deploymentOrigin)
                session?.csrfToken?.let { header("X-CSRF-Token", it) }
            }
            configure()
        }
        if (!response.status.isSuccess()) {
            if (response.status.value == 401 && session != null) sessionState.clear(session)
            val error = try {
                apiJson.decodeFromString<ErrorResponse>(response.bodyAsText())
            } catch (_: SerializationException) {
                null
            }
            throw ApiFailure.Http(
                response.status.value,
                error?.code,
                error?.message ?: "The server could not complete the request.",
            )
        }
        response
    } catch (_: HttpRequestTimeoutException) {
        throw ApiFailure.Timeout()
    } catch (_: IOException) {
        throw ApiFailure.Network()
    }

}

private const val sessionCookieName = "__Host-kh_session"

private fun requireHttpsOrigin(url: Url) {
    require(url.protocol == URLProtocol.HTTPS && url.host.isNotEmpty())
    require(url.user == null && url.password == null)
    require(url.encodedPath in listOf("", "/") && url.parameters.isEmpty() && !url.trailingQuery && url.fragment.isEmpty())
}

internal expect fun createPlatformApiClient(): HttpClient

internal val apiJson = Json {
    ignoreUnknownKeys = true
    classDiscriminator = "status"
}

private inline fun <reified T> HttpRequestBuilder.jsonBody(value: T) {
    contentType(ContentType.Application.Json)
    setBody(apiJson.encodeToString(value))
}

internal fun HttpClientConfig<*>.configureApiClient() {
    followRedirects = false
    expectSuccess = false
    install(HttpRequestRetry) {
        maxRetries = 1
        retryOnExceptionIf { _, _ -> false }
        retryIf { request, response ->
            request.method == HttpMethod.Get && response.status.value in setOf(502, 503, 504)
        }
        delayMillis { 250 }
    }
    install(HttpTimeout) {
        requestTimeoutMillis = 15_000
    }
}
