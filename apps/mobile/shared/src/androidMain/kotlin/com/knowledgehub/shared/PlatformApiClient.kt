package com.knowledgehub.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import okhttp3.CookieJar

internal actual fun createPlatformApiClient(): HttpClient = HttpClient(OkHttp) {
    configureApiClient()
    engine { configureSessionTransport() }
}

internal fun OkHttpConfig.configureSessionTransport() {
    config {
        cookieJar(CookieJar.NO_COOKIES)
        retryOnConnectionFailure(false)
    }
}
