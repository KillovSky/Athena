// Certificado autoassinado: recusado sem fixação, aceito só com a impressão correta.
import com.killovsky.athena.core.Catalog
import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.core.UrlTransport
import com.killovsky.athena.data.Pinning
import java.io.File
import javax.net.ssl.SSLException

fun main(args: Array<String>) {
    val (url, catalogPath) = args
    val catalog = Catalog(File(catalogPath).readText())
    var failures = 0

    fun check(label: String, condition: Boolean) {
        println((if (condition) "ok     " else "FALHOU ") + label)
        if (!condition) failures++
    }

    fun client(pin: String) =
        IrisClient(url, "User", "senha-de-teste", catalog, UrlTransport { Pinning.configure(it, pin) })

    val pin = Pinning.untrustedFingerprint(url)
    check("impressão capturada", pin?.length == 95)
    check("sem fixação é recusado", runCatching { client("").login() }.exceptionOrNull() is SSLException)
    val wrong = "00:".repeat(31) + "00"
    check("impressão errada é recusada", runCatching { client(wrong).login() }.exceptionOrNull() is SSLException)
    val trusted = client(pin.orEmpty())
    check("impressão correta conecta", trusted.login().isNotEmpty())
    check("ação pelo transporte do app", trusted.json("send", mapOf("chatId" to "1@g.us", "text" to "olá")).containsKey("ok"))

    kotlin.system.exitProcess(if (failures == 0) 0 else 1)
}
