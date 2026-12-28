package com.killovsky.athena.core.bot

import com.killovsky.athena.core.asList
import com.killovsky.athena.core.flag

/** Ajustes do módulo de comandos, com os mesmos significados usados nos parceiros. */
data class BotConfig(
    val prefixes: List<String> = listOf("!", "/"),
    val owners: List<String> = emptyList(),
    val unknownReply: Boolean = false,
    /** Atende também comandos enviados pelo próprio número da Íris. */
    val fromMe: Boolean = false,
    val allowAdmin: Boolean = false,
    val allowExec: Boolean = false,
    /** Intervalo mínimo entre comandos da mesma pessoa; donos não são limitados. */
    val cooldownSeconds: Int = 0,
) {
    fun allows(permission: String?): Boolean = when (permission) {
        null -> true
        "admin" -> allowAdmin
        "exec" -> allowExec
        else -> false
    }

    fun toMap(): Map<String, Any?> = mapOf(
        "prefixes" to prefixes,
        "owners" to owners,
        "unknownReply" to unknownReply,
        "fromMe" to fromMe,
        "admin" to allowAdmin,
        "exec" to allowExec,
        "cooldown" to cooldownSeconds,
    )

    companion object {
        fun fromMap(map: Map<String, Any?>) = BotConfig(
            prefixes = map["prefixes"].asList().map { it.toString() }.filter { it.isNotEmpty() },
            owners = map["owners"].asList().map { it.toString() },
            unknownReply = map.flag("unknownReply"),
            fromMe = map.flag("fromMe"),
            allowAdmin = map.flag("admin"),
            allowExec = map.flag("exec"),
            cooldownSeconds = (map["cooldown"] as? Long)?.toInt() ?: 0,
        )
    }
}
