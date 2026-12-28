package com.killovsky.athena.core.bot

import com.killovsky.athena.core.AuthException
import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.core.IrisException
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.Transport
import com.killovsky.athena.core.asObject
import com.killovsky.athena.core.text
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

sealed class StreamState {
    object Connecting : StreamState()
    object Connected : StreamState()
    class Waiting(val reason: String, val seconds: Long) : StreamState()
}

/**
 * Eventos da Iris por Socket.IO (Engine.IO v4), no transporte long-polling: usa o mesmo HTTP
 * do restante do app, inclusive o certificado fixado. Uma instância serve para uma execução.
 */
class EventStream(private val client: IrisClient, private val transport: Transport) {
    private val stopped = CountDownLatch(1)

    @Volatile
    private var path = ""

    @Volatile
    private var cookie = ""

    private val running get() = stopped.count > 0

    /**
     * Bloqueia entregando cada mensagem recebida, com reconexão em espera exponencial.
     * Retorna após [stop]; lança [AuthException] se o login for recusado.
     */
    fun run(onState: (StreamState) -> Unit, onMessage: (Map<String, Any?>) -> Unit) {
        var delay = 1L
        while (running) {
            try {
                onState(StreamState.Connecting)
                open()
                while (running) {
                    poll(
                        onConnected = {
                            delay = 1
                            onState(StreamState.Connected)
                        },
                        onMessage = onMessage,
                    )
                }
            } catch (error: AuthException) {
                throw error
            } catch (error: Exception) {
                if (!running) return
                onState(StreamState.Waiting(error.message ?: error.javaClass.simpleName, delay))
                stopped.await(delay, TimeUnit.SECONDS)
                delay = (delay * 2).coerceAtMost(60)
            }
        }
    }

    /** Encerra a conexão. Faz uma requisição, portanto não chame na thread principal do Android. */
    fun stop() {
        stopped.countDown()
        // Fechar a sessão no servidor libera a leitura que está aguardando.
        if (path.isNotEmpty()) runCatching { send("POST", "1") }
    }

    private fun open() {
        // A Iris pode ter reiniciado desde a última conexão, então a sessão é renovada.
        cookie = "terminal_sid=" + client.login(stale = client.sessionId)
        path = "/socket.io/?EIO=4&transport=polling"
        val handshake = send("GET")
        if (!handshake.startsWith("0")) throw IrisException("Resposta inesperada do Socket.IO.")
        path += "&sid=" + Json.parse(handshake.drop(1)).asObject().orEmpty().text("sid")
        send("POST", "40")
    }

    /** Busca os pacotes pendentes; o servidor separa vários com U+001E. */
    private fun poll(onConnected: () -> Unit, onMessage: (Map<String, Any?>) -> Unit) {
        for (packet in send("GET").split('\u001e')) {
            if (!running) return
            when {
                packet == "2" -> send("POST", "3")
                packet.startsWith("40") -> onConnected()
                packet == "1" || packet.startsWith("41") || packet.startsWith("44") ||
                    packet.startsWith("42[\"error\"") -> throw IrisException("Conexão encerrada pela Íris.")
                // Os eventos de log são grandes e frequentes: só as mensagens são decodificadas.
                packet.startsWith("42[\"whatsapp:message\",") -> {
                    val event = Json.parse(packet.drop(2)) as? List<*>
                    event?.getOrNull(1).asObject()?.let(onMessage)
                }
            }
        }
    }

    private fun send(method: String, body: String? = null): String {
        val headers = mapOf("Cookie" to cookie, "Content-Type" to "text/plain;charset=UTF-8")
        val reply = transport.send(method, client.baseUrl + path, headers, body?.toByteArray())
        if (reply.status != 200) throw IrisException("Socket.IO: HTTP ${reply.status}")
        return reply.text()
    }
}
