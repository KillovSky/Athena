package com.killovsky.athena.core

import java.io.IOException
import java.net.URLEncoder

class IrisException(message: String) : IOException(message)

/** Credenciais recusadas: repetir faz a Iris bloquear o IP, então o cliente não insiste. */
class AuthException(message: String) : IOException(message)

data class ExecResult(val ok: Boolean, val stdout: String, val stderr: String, val exitCode: Long) {
    val output: String get() = listOf(stdout, stderr).filter { it.isNotEmpty() }.joinToString("\n")
}

/** Sessão autenticada com a Iris. Chamadas bloqueiam: use fora da thread principal. */
class IrisClient(
    val baseUrl: String,
    private val username: String,
    private val password: String,
    val catalog: Catalog,
    private val transport: Transport = UrlTransport(),
) {
    @Volatile
    var sessionId: String? = null
        private set

    private var refusal: AuthException? = null

    @Synchronized
    fun login(stale: String? = null): String {
        sessionId?.takeIf { it != stale }?.let { return it }
        refusal?.let { throw it }
        val credentials = Json.write(mapOf("username" to username, "password" to password))
        val reply = send("POST", "/login", credentials.toByteArray(), session = null)
        val body = decode(reply)
        if (reply.status == 401) {
            val left = body["remaining"]?.let { " Tentativas restantes: $it." }.orEmpty()
            throw AuthException("Usuário ou senha recusados.$left").also { refusal = it }
        }
        val session = body.text("sessionId")
        if (session.isEmpty()) throw IrisException("Resposta de login inesperada (HTTP ${reply.status}).")
        sessionId = session
        return session
    }

    fun logout() {
        val current = sessionId ?: return
        runCatching { send("POST", "/logout", null, current) }
        sessionId = null
    }

    /** Executa uma ação do catálogo e devolve a resposta bruta. */
    fun call(name: String, params: Map<String, Any?> = emptyMap()): HttpReply {
        val action = catalog[name]
        val values = LinkedHashMap(params.filterValues { it != null })
        val missing = action.required.filter { it !in values }
        require(missing.isEmpty()) { "Faltam parâmetros: ${missing.joinToString()}" }

        var path = action.path
        for (key in values.keys.toList()) {
            if ("{$key}" in path) path = path.replace("{$key}", encode(values.remove(key)))
        }
        var body: ByteArray? = null
        if (action.method == "GET" || action.method == "DELETE") {
            if (values.isNotEmpty()) {
                path += values.entries.joinToString("&", "?") { "${encode(it.key)}=${encode(it.value)}" }
            }
        } else {
            body = Json.write(values).toByteArray()
        }

        val session = sessionId ?: login()
        var reply = send(action.method, path, body, session)
        if (reply.status == 401) reply = send(action.method, path, body, login(stale = session))
        // O /exec responde 400 com o resultado quando o comando falha.
        if (reply.status >= 300 && !(name == "exec" && reply.status == 400)) {
            val reason = decode(reply).text("error").ifEmpty { reply.text().take(200) }
            throw IrisException("$name: HTTP ${reply.status} $reason")
        }
        return reply
    }

    fun json(name: String, params: Map<String, Any?> = emptyMap()): Map<String, Any?> = decode(call(name, params))

    fun exec(command: String, mode: String = "shell", timeoutMs: Long = 30_000): ExecResult {
        val body = json("exec", mapOf("command" to command, "mode" to mode, "timeoutMs" to timeoutMs))
        return ExecResult(
            ok = body.flag("ok"),
            stdout = body.text("stdout"),
            stderr = body.text("stderr").ifEmpty { body.text("error") },
            exitCode = body["exitCode"] as? Long ?: -1,
        )
    }

    private fun send(method: String, path: String, body: ByteArray?, session: String?): HttpReply {
        val headers = buildMap {
            put("Content-Type", "application/json; charset=utf-8")
            if (session != null) put("Authorization", "Bearer $session")
        }
        val reply = transport.send(method, baseUrl + path, headers, body)
        if (reply.status in 301..308) {
            throw IrisException("A Iris redirecionou a conexão. Use o endereço https:// (porta 3443 por padrão).")
        }
        return reply
    }

    private fun decode(reply: HttpReply): Map<String, Any?> =
        runCatching { Json.parseObject(reply.text()) }.getOrDefault(emptyMap())

    private fun encode(value: Any?): String = URLEncoder.encode(value.toString(), "UTF-8").replace("+", "%20")
}
