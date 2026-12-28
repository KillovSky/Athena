package com.killovsky.athena.core.bot

import com.killovsky.athena.core.asObject
import com.killovsky.athena.core.flag
import com.killovsky.athena.core.text

/** Evento whatsapp:message acrescido dos campos de comando. */
class IncomingMessage private constructor(
    val data: Map<String, Any?>,
    val prefix: String,
    val command: String,
    val arg: String,
    val isOwner: Boolean,
) {
    val id get() = data.text("id")
    val chatId get() = data.text("chatId")
    val senderId get() = data.text("senderId")
    val senderName get() = data.text("senderName")
    val body get() = data.text("body")
    val key get() = data["key"].asObject().orEmpty()
    val isGroup get() = data.flag("isGroup")
    val fromMe get() = data.flag("fromMe")
    val args get() = arg.split(WHITESPACE).filter { it.isNotEmpty() }

    /** Os dados originais mais os campos calculados. */
    fun env(): Map<String, Any?> = data + mapOf(
        "isCmd" to command.isNotEmpty(),
        "prefix" to prefix,
        "command" to command,
        "arg" to arg,
        "args" to args,
        "isOwner" to isOwner,
    )

    companion object {
        private val WHITESPACE = Regex("\\s+")

        /** Parte do ID antes do domínio e do sufixo de dispositivo. */
        fun number(jid: String): String = jid.substringBefore('@').substringBefore(':')

        fun parse(data: Map<String, Any?>, config: BotConfig): IncomingMessage {
            val body = data.text("body")
            val prefix = config.prefixes.firstOrNull { body.startsWith(it) }.orEmpty()
            val words = if (prefix.isEmpty()) {
                emptyList()
            } else {
                body.removePrefix(prefix).trimStart().split(WHITESPACE, limit = 2)
            }
            val sender = number(data.text("senderId"))
            return IncomingMessage(
                data = data,
                prefix = prefix,
                command = words.getOrElse(0) { "" }.lowercase(),
                arg = words.getOrElse(1) { "" },
                isOwner = config.owners.any { number(it) == sender },
            )
        }
    }
}
