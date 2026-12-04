package com.knowledgehub.shared

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant

internal interface SessionStorage {
    fun read(): String?
    fun write(value: String)
    fun clear()
}

internal class StoredSession(val token: String, val expiresAt: Instant) {
    fun encode(): String = "$token\n${expiresAt.toEpochMilliseconds()}"

    companion object {
        fun decode(value: String): StoredSession? {
            val token = value.substringBefore('\n')
            if (!sessionToken.matches(token)) return null
            val epochMillis = value.substringAfter('\n', "").toLongOrNull() ?: return null
            return StoredSession(token, Instant.fromEpochMilliseconds(epochMillis))
        }
    }
}

internal class ActiveSession(val credential: StoredSession, val csrfToken: String?)

internal class SessionState(private val storage: SessionStorage?, private val clock: Clock) {
    private var active: ActiveSession? = null

    suspend fun current(): ActiveSession? = sessionStateLock.withLock { currentLocked() }

    suspend fun restore(): ActiveSession? = sessionStateLock.withLock {
        currentLocked()?.let { return@withLock it }
        withStorage {
            val encoded = read() ?: return@withStorage null
            val credential = StoredSession.decode(encoded)
            if (credential == null || clock.now() >= credential.expiresAt) {
                clear()
                null
            } else {
                ActiveSession(credential, null).also { active = it }
            }
        }
    }

    suspend fun start(credential: StoredSession, csrfToken: String) = sessionStateLock.withLock {
        val session = ActiveSession(credential, csrfToken)
        if (storage == null) {
            active = session
        } else {
            withStorage {
                write(credential.encode())
                active = session
            }
        }
    }

    suspend fun refresh(expected: ActiveSession, csrfToken: String) = sessionStateLock.withLock {
        if (active?.credential === expected.credential) {
            active = ActiveSession(expected.credential, csrfToken)
        }
    }

    suspend fun clear(expected: ActiveSession) = sessionStateLock.withLock {
        if (active?.credential === expected.credential) clearLocked(expected)
    }

    private suspend fun currentLocked(): ActiveSession? {
        val session = active ?: return null
        if (clock.now() < session.credential.expiresAt) return session
        clearLocked(session)
        return null
    }

    private suspend fun clearLocked(session: ActiveSession) {
        active = null
        withStorage {
            if (read() == session.credential.encode()) clear()
        }
    }

    private suspend fun <T> withStorage(action: SessionStorage.() -> T): T? {
        val store = storage ?: return null
        return withContext(Dispatchers.IO + NonCancellable) {
            try {
                store.action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                throw ApiFailure.SessionStorage()
            }
        }
    }
}

// Compare and clear the saved record atomically across clients in the same process.
private val sessionStateLock = Mutex()
internal val sessionToken = Regex("[A-Za-z0-9_-]{43}")
