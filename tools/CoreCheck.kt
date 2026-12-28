// Verificação do núcleo contra o terminal real da Iris (ver tools/check.sh).
import com.killovsky.athena.core.*
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

// O HttpURLConnection do JDK recusa PATCH (o do Android aceita), por isso o teste usa java.net.http.
private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
private val jdk = Transport { method, url, headers, body ->
    val request = HttpRequest.newBuilder(URI(url))
    headers.forEach(request::header)
    request.method(method, body?.let(HttpRequest.BodyPublishers::ofByteArray) ?: HttpRequest.BodyPublishers.noBody())
    val response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray())
    HttpReply(response.statusCode(), response.headers().firstValue("content-type").orElse(""), response.body())
}

private var failures = 0

private fun check(label: String, condition: Boolean) {
    println((if (condition) "ok     " else "FALHOU ") + label)
    if (!condition) failures++
}

private fun fails(block: () -> Unit) = runCatching(block).exceptionOrNull()

fun main(args: Array<String>) {
    val (url, catalogPath, commandsPath) = args
    val catalog = Catalog(File(catalogPath).readText())
    check("catálogo completo", catalog.actions.size == 47)
    val sample = mapOf("t" to "ação 🏓 \"x\"\n\\", "n" to 3L, "l" to listOf(true, null))
    check("JSON ida e volta", Json.parse(Json.write(sample)) == sample && Json.parse(Json.write(sample, true)) == sample)

    val client = IrisClient(url, "User", "senha-de-teste", catalog, jdk)
    check("saúde", client.json("health").flag("ok"))
    check("login", client.login().isNotEmpty())
    check("envio de texto", client.json("send", mapOf("chatId" to "1@g.us", "text" to "olá")).flag("ok"))
    check("rota com parâmetro", client.json("group", mapOf("chatId" to "123@g.us"))["group"].asObject() != null)
    check("parâmetro obrigatório", fails { client.call("send") } != null)
    check("shell respeita a lista", !client.exec("touch /tmp/nao").ok)

    val store = CommandStore(client)
    val first = store.load(commandsPath)
    check("arquivo ausente vira lista vazia", first.commands.isEmpty())
    val command = DynamicCommand("oi", aliases = listOf("ola"), reply = "Olá, {{user}}! '); process.exit(); ('")
    val revision = store.save(commandsPath, listOf(command), first.revision)
    val second = store.load(commandsPath)
    check("grava e relê sem executar o conteúdo", second.commands == listOf(command) && second.revision == revision)
    check("detecta edição concorrente", fails { store.save(commandsPath, emptyList(), first.revision) } != null)
    check("recusa comando inválido", fails { store.save(commandsPath, listOf(DynamicCommand("a b")), revision) } != null)
    val kept = DynamicCommand.fromMap(mapOf("command" to "x", "reply" to "y", "_comment" to "nota"))
    check("preserva campos desconhecidos", kept.toMap()["_comment"] == "nota")
    check("nomes repetidos", DynamicCommand.duplicates(listOf(command, DynamicCommand("ola", reply = "."))) == listOf("ola"))
    check("prévia", DynamicCommand.preview("{{ user }} {{nada}}", mapOf("user" to "Ana")) == "Ana {{nada}}")

    val wrong = IrisClient(url, "User", "errada", catalog, jdk)
    val refused = fails { wrong.login() }
    check("senha errada", refused is AuthException)
    check("não repete tentativa recusada", fails { wrong.login() } === refused)
    client.logout()
    check("logout", client.sessionId == null)

    kotlin.system.exitProcess(if (failures == 0) 0 else 1)
}
