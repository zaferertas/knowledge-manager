package com.knowledgehub.shared

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidLiveApiTest {
    @Test
    fun liveHttpsParity() {
        val args = InstrumentationRegistry.getArguments()
        val endpoint = args.getString("mobileSmokeOrigin")
        val encodedCertificate = args.getString("mobileSmokeCertificate")
        assumeTrue("Set the mobile smoke Gradle properties", endpoint != null && encodedCertificate != null)
        requireNotNull(endpoint)
        val root = CertificateFactory.getInstance("X.509").generateCertificate(
            Base64.decode(requireNotNull(encodedCertificate), Base64.DEFAULT).inputStream(),
        )
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null)
                setCertificateEntry("native-smoke", root)
            })
        }.trustManagers.filterIsInstance<X509TrustManager>().single()
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking {
            runLiveApiSmoke(endpoint, newClient = {
                HttpClient(OkHttp) {
                    configureApiClient()
                    engine {
                        configureSessionTransport()
                        config { sslSocketFactory(tls.socketFactory, trust) }
                    }
                }
            }, newStorage = { AndroidSessionStorage(context, endpoint) })
        }
    }
}
