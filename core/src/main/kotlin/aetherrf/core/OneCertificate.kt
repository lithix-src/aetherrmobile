package aetherrf.core

import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

internal fun sha256(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

/**
 * Trusts one certificate and no other: the one that the station made itself, and whose SHA-256 was in the code. This is stricter than
 * usual, so its name and its dates do not matter, and neither do the certificates that Android trusts.
 */
internal class OneCertificate(private val mark: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val first = chain?.firstOrNull() ?: throw CertificateException("no certificate")
        if (sha256(first.encoded) != mark) throw CertificateException("another certificate than the one in the code")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?): Unit = throw CertificateException("this is no server")
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    companion object {
        /** Checks certificates as Android does. */
        val shared: OkHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
        private val clients = ConcurrentHashMap<String, OkHttpClient>()

        /** Each certificate has a client of its own, so that no connection is shared between two of them. */
        fun client(mark: String): OkHttpClient = clients.getOrPut(mark) {
            val trust = OneCertificate(mark)
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
            shared.newBuilder().sslSocketFactory(tls.socketFactory, trust).hostnameVerifier { _, _ -> true }.build()
        }
    }
}
