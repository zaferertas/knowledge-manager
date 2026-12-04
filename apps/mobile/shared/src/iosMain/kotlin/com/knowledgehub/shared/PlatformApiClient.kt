package com.knowledgehub.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinClientEngineConfig

internal actual fun createPlatformApiClient(): HttpClient = HttpClient(Darwin) {
    configureApiClient()
    engine { configureSessionTransport() }
}

internal fun DarwinClientEngineConfig.configureSessionTransport() {
    configureSession {
        HTTPShouldSetCookies = false
        HTTPCookieStorage = null
    }
}
