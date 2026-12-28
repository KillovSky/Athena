package com.killovsky.athena.core

/** Converte o que foi digitado num formulário para o tipo que cada parâmetro espera. */
object Params {
    private val BOOLEANS = setOf(
        "fromMe", "asSticker", "asGif", "ptt", "remove", "unfollow", "block", "enabled", "ignore_group", "restrict",
    )
    private val NUMBERS = setOf("duration", "count", "timestamp", "limit", "timeoutMs")

    fun isBoolean(name: String) = name in BOOLEANS

    fun convert(name: String, text: String): Any? {
        if (text.isBlank()) return null
        return when (name) {
            in BOOLEANS -> text.trim().toBooleanStrict()
            in NUMBERS -> requireNotNull(text.trim().toLongOrNull()) { "$name precisa ser um número." }
            "mentions" -> text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            "quotedMsgKey" -> Json.parseObject(text)
            else -> text
        }
    }
}
