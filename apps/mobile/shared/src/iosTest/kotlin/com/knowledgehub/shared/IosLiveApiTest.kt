@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.knowledgehub.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.http.Url
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.runBlocking
import platform.CoreFoundation.CFArrayAppendValue
import platform.CoreFoundation.CFArrayCreateMutable
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFRelease
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.NSURLSessionAuthChallengeUseCredential
import platform.Foundation.create
import platform.Foundation.serverTrust
import platform.Security.SecCertificateCreateWithData
import platform.Security.SecTrustEvaluateWithError
import platform.Security.SecTrustSetAnchorCertificates
import platform.Security.SecTrustSetAnchorCertificatesOnly
import platform.Security.errSecSuccess
import kotlin.io.encoding.Base64
import kotlin.test.Test

class IosLiveApiTest {
    @Test
    fun liveHttpsParity() {
        val env = NSProcessInfo.processInfo.environment
        val endpoint = checkNotNull(env["MOBILE_SMOKE_ORIGIN"] as? String)
        val encoded = checkNotNull(env["MOBILE_SMOKE_CERTIFICATE"] as? String)
        val der = Base64.decode(encoded)
        val data = checkNotNull(der.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), der.size.toLong()) })
        val certificate = try {
            checkNotNull(SecCertificateCreateWithData(null, data))
        } finally {
            CFRelease(data)
        }
        try {
            val host = Url(endpoint).host
            val store = object : SessionStorage {
                private var saved: String? = null
                override fun read(): String? = saved
                override fun write(value: String) { saved = value }
                override fun clear() { saved = null }
            }
            runBlocking {
                runLiveApiSmoke(endpoint, newClient = {
                    HttpClient(Darwin) {
                        configureApiClient()
                        engine {
                            configureSessionTransport()
                            handleChallenge { _, _, challenge, complete ->
                                val protection = challenge.protectionSpace
                                val trust = protection.serverTrust
                                val valid = if (
                                    trust != null && protection.host == host &&
                                    protection.authenticationMethod == NSURLAuthenticationMethodServerTrust
                                ) {
                                    val anchors = checkNotNull(CFArrayCreateMutable(null, 1, null))
                                    try {
                                        CFArrayAppendValue(anchors, certificate)
                                        SecTrustSetAnchorCertificates(trust, anchors) == errSecSuccess &&
                                            SecTrustSetAnchorCertificatesOnly(trust, true) == errSecSuccess &&
                                            SecTrustEvaluateWithError(trust, null)
                                    } finally {
                                        CFRelease(anchors)
                                    }
                                } else {
                                    false
                                }
                                if (valid) {
                                    complete(NSURLSessionAuthChallengeUseCredential, NSURLCredential.create(trust = checkNotNull(trust)))
                                } else {
                                    complete(NSURLSessionAuthChallengeCancelAuthenticationChallenge, null)
                                }
                            }
                        }
                    }
                }, newStorage = { store })
            }
        } finally {
            CFRelease(certificate)
        }
    }
}
