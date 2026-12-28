package com.killovsky.athena.core

import java.net.HttpURLConnection
import java.net.URL

class HttpReply(val status: Int, val contentType: String, val body: ByteArray) {
    fun text(): String = body.toString(Charsets.UTF_8)
}

fun interface Transport {
    fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpReply
}

/** Transporte padrão. [configure] ajusta a conexão antes do envio (certificado fixado, por exemplo). */
class UrlTransport(private val configure: (HttpURLConnection) -> Unit = {}) : Transport {
    override fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpReply {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = false
            configure(connection)
            // Map.forEach do Java só existe a partir da API 24.
            for ((name, value) in headers) connection.setRequestProperty(name, value)
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            val data = stream?.use { it.readBytes() } ?: ByteArray(0)
            return HttpReply(status, connection.contentType.orEmpty(), data)
        } finally {
            connection.disconnect()
        }
    }
}
