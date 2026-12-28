package com.killovsky.athena.core.bot

import com.killovsky.athena.core.DynamicCommand
import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.asObject
import com.killovsky.athena.core.flag
import com.killovsky.athena.core.objects
import com.killovsky.athena.core.text

/**
 * Identifica comandos nas mensagens recebidas e responde pela API.
 * Os comandos embutidos espelham os dos parceiros; os demais vêm de [localCommands].
 */
class Bot(
    private val client: IrisClient,
    private val config: () -> BotConfig,
    private val localCommands: () -> List<DynamicCommand>,
    private val log: (String) -> Unit,
    /** Executa o código de um comando; quem roda fora do Android não precisa fornecer. */
    private val script: (String, Map<String, Any?>) -> String = { _, _ -> error("Código indisponível aqui.") },
) {
    private class BuiltIn(val ownerOnly: Boolean = false, val run: (IncomingMessage) -> Unit)

    private val builtIns: Map<String, BuiltIn> = linkedMapOf(
        "atmenu" to BuiltIn(run = ::menu),
        "atping" to BuiltIn(run = ::ping),
        "atenv" to BuiltIn(run = ::showEnv),
        "atgrupo" to BuiltIn(run = ::group),
        "atapi" to BuiltIn(ownerOnly = true, run = ::api),
    )

    private val lastUse = HashMap<String, Long>()

    fun handle(data: Map<String, Any?>) {
        val settings = config()
        val message = IncomingMessage.parse(data, settings)
        // A marca identifica respostas de parceiros; sem este filtro, um responderia ao outro sem parar.
        if (message.fromMe && (!settings.fromMe || message.body.startsWith(MARK))) return

        try {
            route(message, settings)
        } catch (error: Exception) {
            log("Erro em ${message.command}: ${error.message}")
            runCatching { reply(message, "Erro: ${error.message}".take(500)) }
        }
    }

    private fun route(message: IncomingMessage, settings: BotConfig) {
        if (TRIGGERS.any { message.body.contains(it, ignoreCase = true) }) {
            reply(message, "✔️ OK!")
            return
        }
        if (message.command.isEmpty()) return

        val builtIn = builtIns[message.command]
        val local = localCommands().firstOrNull { it.enabled && message.command in it.names }
        // Ignora sem responder: um aviso a cada tentativa também seria flood.
        if ((builtIn != null || local != null) && !message.isOwner && isCoolingDown(message, settings)) return
        when {
            builtIn != null -> if (!builtIn.ownerOnly || message.isOwner) {
                builtIn.run(message)
                record(message)
            }
            local != null -> runLocal(local, message)
            settings.unknownReply -> reply(message, "Esse comando não existe ainda!")
        }
    }

    private fun isCoolingDown(message: IncomingMessage, settings: BotConfig): Boolean {
        val now = System.nanoTime()
        val previous = lastUse[message.senderId]
        if (previous != null && now - previous < settings.cooldownSeconds * 1_000_000_000L) return true
        lastUse[message.senderId] = now
        return false
    }

    private fun record(message: IncomingMessage) {
        val author = message.senderName.ifEmpty { IncomingMessage.number(message.senderId) }
        log("${message.prefix}${message.command} de $author")
    }

    private fun runLocal(command: DynamicCommand, message: IncomingMessage) {
        if (command.groupOnly && !message.isGroup) return reply(message, "Esse comando só funciona em grupos.")
        if (command.adminOnly && !message.isOwner && !isGroupAdmin(message)) {
            return reply(message, "Esse comando é só para administradores.")
        }
        val values = mapOf(
            "user" to message.senderName.ifEmpty { IncomingMessage.number(message.senderId) },
            "sender" to IncomingMessage.number(message.senderId),
            "group" to if (message.isGroup) message.chatId else "privado",
            "text" to message.body,
            "args" to message.args.joinToString(" "),
            "prefix" to message.prefix,
            "command" to message.command,
        )
        val text = if (command.code.isBlank()) {
            // Linhas "---" separam respostas alternativas; uma é sorteada.
            val options = command.reply.split(ALTERNATIVES).map { it.trim() }.filter { it.isNotEmpty() }
            DynamicCommand.preview(options.randomOrNull().orEmpty(), values)
        } else {
            script(command.code, values + mapOf("args" to message.args, "pushName" to message.senderName))
        }
        if (command.media.isEmpty()) {
            if (text.isNotEmpty()) reply(message, text)
        } else {
            sendMedia(message, command, text)
        }
        record(message)
    }

    private fun sendMedia(message: IncomingMessage, command: DynamicCommand, text: String) {
        val media = mediaParams(client, command.media, command.mediaType)
        // Áudio não aceita legenda: o texto vai em uma mensagem separada.
        val audio = media["mimetype"].toString().startsWith("audio/")
        val caption = if (text.isEmpty() || audio) emptyMap() else mapOf("caption" to MARK + text)
        client.json("sendMedia", media + caption + mapOf("chatId" to message.chatId, "quotedMsgKey" to message.key))
        if (audio && text.isNotEmpty()) reply(message, text)
    }

    private fun isGroupAdmin(message: IncomingMessage): Boolean {
        if (!message.isGroup) return false
        val sender = IncomingMessage.number(message.senderId)
        return client.json("participants", mapOf("chatId" to message.chatId))
            .objects("participants")
            .any { it["admin"] != null && IncomingMessage.number(it.text("id")) == sender }
    }

    private fun reply(message: IncomingMessage, text: String) {
        client.json(
            "send",
            mapOf(
                "chatId" to message.chatId,
                "text" to MARK + text,
                "quotedMsgKey" to message.key,
                "quotedBody" to message.body,
                "senderParticipant" to message.senderId,
            ),
        )
    }

    private fun menu(message: IncomingMessage) {
        val local = localCommands().filter { it.enabled }.map { it.command }
        val names = (builtIns.keys + local).joinToString("\n") { message.prefix + it }
        reply(message, "Comandos Athena:\n$names")
    }

    private fun ping(message: IncomingMessage) {
        client.json(
            "react",
            mapOf(
                "chatId" to message.chatId,
                "msgId" to message.id,
                "emoji" to "🏓",
                "remoteJid" to message.key["remoteJid"],
                "senderId" to message.senderId,
            ),
        )
        reply(message, "Pong! (Athena)")
    }

    private fun showEnv(message: IncomingMessage) = reply(message, Json.write(message.env(), pretty = true).take(LIMIT))

    private fun group(message: IncomingMessage) {
        if (!message.isGroup) return reply(message, "Use em um grupo.")
        val group = client.json("group", mapOf("chatId" to message.chatId))["group"].asObject().orEmpty()
        reply(
            message,
            "${group.text("name")}: ${group.text("memberCount")} membros, prefixo ${group.text("prefix")}",
        )
    }

    /** !atapi <ação> {json} */
    private fun api(message: IncomingMessage) {
        val parts = message.arg.split(Regex("\\s+"), limit = 2)
        val name = parts[0]
        val raw = parts.getOrElse(1) { "" }.ifBlank { "{}" }
        val action = client.catalog[name]
        require(config().allows(action.permission)) { "'$name' exige a permissão ${action.permission}." }
        val params = runCatching { Json.parseObject(raw) }.getOrElse { error("Parâmetros: esperado um objeto JSON") }
        val response = client.call(name, params)
        reply(message, if (name == "media") "${response.body.size} bytes" else response.text().take(LIMIT))
    }

    companion object {
        /** Nomes que os comandos do usuário não podem usar. */
        val BUILT_IN_NAMES = setOf("atmenu", "atping", "atenv", "atgrupo", "atapi")

        /** U+200B, invisível no WhatsApp. */
        const val MARK = "\u200b"
        private const val LIMIT = 3500
        private val ALTERNATIVES = Regex("(?m)^---[ \\t]*$")
        private val TRIGGERS = listOf("athena test 123 +@", "athenatest123+@")
    }
}
