// O módulo de comandos contra o Socket.IO real da Iris (ver tools/check.sh).
import com.killovsky.athena.core.AuthException
import com.killovsky.athena.core.Catalog
import com.killovsky.athena.core.DynamicCommand
import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.UrlTransport
import com.killovsky.athena.core.asList
import com.killovsky.athena.core.bot.Bot
import com.killovsky.athena.core.bot.BotConfig
import com.killovsky.athena.core.bot.EventStream
import com.killovsky.athena.core.bot.StreamState
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val OWNER = "5511888888888@s.whatsapp.net"
private const val ADMIN = "5511111111111@s.whatsapp.net"

fun main(args: Array<String>) {
    val (url, catalogPath, auxiliary, restartCommand) = args
    val transport = UrlTransport()
    val client = IrisClient(url, "User", "senha-de-teste", Catalog(File(catalogPath).readText()), transport)
    var config = BotConfig(owners = listOf("5511888888888"))
    val commands = listOf(
        DynamicCommand("oi", aliases = listOf("ola"), reply = "Olá {{user}} ({{args}}) em {{group}}"),
        DynamicCommand("sogrupo", reply = "aqui", groupOnly = true),
        DynamicCommand("chefe", reply = "sim, chefe", adminOnly = true),
        DynamicCommand("desligado", reply = "x", enabled = false),
    )
    var failures = 0
    fun check(label: String, condition: Boolean, detail: Any? = "") {
        println((if (condition) "ok     " else "FALHOU ") + label + if (condition) "" else " -> $detail")
        if (!condition) failures++
    }

    val states = LinkedBlockingQueue<String>()
    val bot = Bot(client, { config }, { commands }) {}
    val stream = EventStream(client, transport)
    val listener = thread {
        stream.run(
            onState = { states.put(if (it is StreamState.Connected) "on" else if (it is StreamState.Waiting) "off" else "…") },
            onMessage = bot::handle,
        )
    }
    fun awaitState(wanted: String): Boolean {
        val deadline = System.currentTimeMillis() + 40_000
        while (System.currentTimeMillis() < deadline) {
            if (states.poll(1, TimeUnit.SECONDS) == wanted) return true
        }
        return false
    }

    fun calls(): List<List<Any?>> =
        Json.parse(transport.send("GET", auxiliary, emptyMap(), null).text()).asList().map { it.asList() }

    /** Envia uma mensagem simulada e devolve os textos respondidos pelo bot. */
    fun say(body: String, sender: String = "5511999999999@s.whatsapp.net", fromMe: Boolean = false, group: Boolean = true, wait: Boolean = true): String {
        calls()
        val message = mapOf("body" to body, "sender" to sender, "fromMe" to fromMe, "group" to group)
        transport.send("POST", auxiliary, emptyMap(), Json.write(message).toByteArray())
        val seen = mutableListOf<List<Any?>>()
        val deadline = System.currentTimeMillis() + if (wait) 8_000 else 1_500
        while (System.currentTimeMillis() < deadline) {
            seen.addAll(calls())
            if (wait && seen.any { it.firstOrNull() == "sendText" }) break
            Thread.sleep(100)
        }
        return seen.joinToString("\n") { "${it.firstOrNull()} ${it.getOrNull(2) ?: ""}" }
    }

    fun expect(label: String, got: String, part: String) = check(label, part in got, got)
    fun silent(label: String, got: String) = check(label, got.isEmpty(), got)

    check("conecta pelo Socket.IO", awaitState("on"))
    val ping = say("!atping")
    expect("reage ao ping", ping, "react 🏓")
    expect("responde com a marca invisível", ping, "sendText \u200bPong! (Athena)")
    expect("frase sem prefixo", say("Athena test 123 +@"), "OK!")
    expect("comando local com variáveis", say("/ola um  dois"), "Olá Ana (um dois) em 123@g.us")
    silent("comando desligado", say("!desligado", wait = false))
    silent("desconhecido fica em silêncio", say("!nada", wait = false))
    expect("somente grupo", say("!sogrupo", group = false), "só funciona em grupos")
    expect("nega quem não é admin", say("!chefe"), "só para administradores")
    expect("admin do grupo passa", say("!chefe", sender = ADMIN), "sim, chefe")
    expect("dados do grupo", say("!atgrupo"), "Grupo: 2 membros, prefixo !")
    silent("api negada a não dono", say("!atapi stats", wait = false))
    expect("api para o dono", say("!atapi stats", sender = OWNER), "uptime")
    expect("ação admin bloqueada", say("!atapi remove {\"chatId\":\"1@g.us\",\"userId\":\"2\"}", sender = OWNER), "permissão admin")
    expect("menu inclui os locais", say("!atmenu"), "!oi")
    silent("ignora o próprio número", say("!atping", fromMe = true, wait = false))
    config = config.copy(fromMe = true)
    expect("atende o próprio número quando ligado", say("!atping", fromMe = true), "Pong")
    silent("nunca responde a mensagem marcada", say("\u200b!atping", fromMe = true, wait = false))
    silent("nem à própria resposta", say("\u200bathena test 123 +@", fromMe = true, wait = false))

    Thread.sleep(27_000)
    expect("segue vivo após um ping do servidor", say("!atping"), "Pong")

    states.clear()
    ProcessBuilder("sh", "-c", restartCommand).inheritIO().start().waitFor()
    check("percebe a queda", awaitState("off"))
    check("reconecta sozinho", awaitState("on"))
    expect("responde após reconectar", say("!atping"), "Pong")

    val before = System.currentTimeMillis()
    stream.stop()
    listener.join(10_000)
    check("stop encerra rápido", !listener.isAlive && System.currentTimeMillis() - before < 5_000)

    val wrong = IrisClient(url, "User", "errada", client.catalog, transport)
    val refused = runCatching { EventStream(wrong, transport).run({}, {}) }.exceptionOrNull()
    check("senha errada encerra sem insistir", refused is AuthException, refused)

    kotlin.system.exitProcess(if (failures == 0) 0 else 1)
}
