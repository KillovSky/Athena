package com.killovsky.athena.core.bot

import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.UrlTransport
import java.net.URLConnection
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Obtém a mídia de um comando (URL ou arquivo no servidor) e monta os parâmetros do sendMedia. */
@OptIn(ExperimentalEncodingApi::class)
internal fun mediaParams(client: IrisClient, source: String, type: String): Map<String, Any?> {
    val name = source.substringBefore('?').substringAfterLast('/').substringAfterLast('\\').ifEmpty { "arquivo" }
    var mime: String? = null
    val data = if (source.startsWith("http://") || source.startsWith("https://")) {
        val reply = UrlTransport { it.instanceFollowRedirects = true }.send("GET", source, emptyMap(), null)
        require(reply.status in 200..299) { "Mídia: HTTP ${reply.status}" }
        require(reply.body.size <= MAX_BYTES) { "Mídia maior que 16 MB." }
        mime = reply.contentType.substringBefore(';').trim().ifEmpty { null }
        Base64.encode(reply.body)
    } else {
        val path = Base64.encode(Json.write(source).toByteArray())
        val script = "(() => { const fs = process.getBuiltinModule('fs'); " +
            "const p = JSON.parse(Buffer.from('$path', 'base64').toString('utf8')); " +
            "if (fs.statSync(p).size > $MAX_BYTES) throw new Error('Mídia maior que 16 MB.'); " +
            "return fs.readFileSync(p).toString('base64'); })()"
        val result = client.exec(script, mode = "node")
        require(result.ok) { "Mídia: ${result.stderr.take(200)}" }
        result.stdout.trim()
    }
    val guess = URLConnection.guessContentTypeFromName(name) ?: when (name.substringAfterLast('.').lowercase()) {
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "ogg", "opus" -> "audio/ogg"
        "webp" -> "image/webp"
        "pdf" -> "application/pdf"
        else -> mime ?: "application/octet-stream"
    }
    val mimetype = when {
        type in listOf("image", "video", "audio") && !guess.startsWith("$type/") ->
            mapOf("image" to "image/jpeg", "video" to "video/mp4", "audio" to "audio/mpeg").getValue(type)
        type == "document" && guess.substringBefore('/') in listOf("image", "video", "audio") -> "application/octet-stream"
        else -> guess
    }
    return mapOf("mediaBase64" to data, "mimetype" to mimetype, "filename" to name)
}

private const val MAX_BYTES = 16 * 1024 * 1024
