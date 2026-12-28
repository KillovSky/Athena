package com.killovsky.athena.data

import android.annotation.SuppressLint
import android.net.http.SslCertificate
import android.os.Build
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Certificados autoassinados são aceitos apenas pela impressão digital SHA-256 que o usuário
 * conferiu. Os demais seguem a validação normal do Android.
 */
object Pinning {
    fun fingerprint(certificate: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString(":") { "%02X".format(it) }

    fun fingerprint(certificate: SslCertificate): String? {
        val x509 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            certificate.x509Certificate
        } else {
            SslCertificate.saveState(certificate).getByteArray("x509-certificate")?.let {
                CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(it)) as X509Certificate
            }
        }
        return x509?.let(::fingerprint)
    }

    fun configure(connection: HttpURLConnection, pin: String) {
        if (connection !is HttpsURLConnection || pin.isEmpty()) return
        val system = systemTrust()
        connection.sslSocketFactory = context(PinnedTrust(pin, system)).socketFactory
        val default = HttpsURLConnection.getDefaultHostnameVerifier()
        connection.hostnameVerifier = HostnameVerifier { host, session ->
            val leaf = session.peerCertificates.firstOrNull() as? X509Certificate
            (leaf != null && fingerprint(leaf) == pin) || default.verify(host, session)
        }
    }

    /**
     * Devolve a impressão do certificado quando o Android não confia nele, ou null quando confia.
     * As duas sondagens só fazem o handshake: nenhum dado é enviado.
     */
    fun untrustedFingerprint(url: String): String? {
        val address = URL(url)
        val port = if (address.port > 0) address.port else 443
        val trusted = runCatching {
            handshake(systemTrust(), address.host, port) { session ->
                HttpsURLConnection.getDefaultHostnameVerifier().verify(address.host, session)
            }
        }.getOrDefault(false)
        if (trusted) return null
        val capture = CapturingTrust()
        handshake(capture, address.host, port) { true }
        return capture.chain?.firstOrNull()?.let(::fingerprint)
    }

    private fun handshake(trust: X509TrustManager, host: String, port: Int, check: (SSLSession) -> Boolean): Boolean =
        (context(trust).socketFactory.createSocket(host, port) as SSLSocket).use { socket ->
            socket.soTimeout = 10_000
            socket.startHandshake()
            check(socket.session)
        }

    private fun context(trust: X509TrustManager): SSLContext =
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }

    private fun systemTrust(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    @SuppressLint("CustomX509TrustManager")
    private class PinnedTrust(private val pin: String, private val system: X509TrustManager) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) =
            system.checkClientTrusted(chain, type)

        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
            if (chain.isEmpty()) throw CertificateException("Servidor sem certificado.")
            if (fingerprint(chain[0]) != pin) system.checkServerTrusted(chain, type)
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
    }

    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private class CapturingTrust : X509TrustManager {
        var chain: Array<X509Certificate>? = null

        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = Unit

        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
            this.chain = chain
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
