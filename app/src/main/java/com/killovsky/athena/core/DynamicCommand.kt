package com.killovsky.athena.core

/**
 * Um comando do plugin iris/dynamic-commands. As regras de validação e de variáveis
 * repetem as da Iris, para que o app não aceite o que ela descartaria.
 */
data class DynamicCommand(
    val command: String,
    val aliases: List<String> = emptyList(),
    val reply: String = "",
    val media: String = "",
    val mediaType: String = "",
    val code: String = "",
    val adminOnly: Boolean = false,
    val groupOnly: Boolean = false,
    val enabled: Boolean = true,
    /** Campos que o app não edita, preservados na gravação. */
    val extra: Map<String, Any?> = emptyMap(),
) {
    val names: List<String> get() = (listOf(command) + aliases).map { it.lowercase() }

    /** Primeiro problema encontrado, ou null se o comando for válido. */
    fun problem(): String? = when {
        !NAME.matches(command) -> "O nome precisa ter de 1 a 32 letras, números, _ ou -."
        aliases.any { !NAME.matches(it) } -> "Há um apelido com caracteres inválidos."
        mediaType.isNotEmpty() && mediaType !in MEDIA_TYPES -> "Tipo de mídia inválido."
        reply.isEmpty() && media.isEmpty() && code.isEmpty() -> "Preencha a resposta, a mídia ou o código."
        else -> null
    }

    fun toMap(): Map<String, Any?> = buildMap {
        putAll(extra)
        put("command", command)
        if (aliases.isNotEmpty()) put("aliases", aliases)
        if (reply.isNotEmpty()) put("reply", reply)
        if (media.isNotEmpty()) put("media", media)
        if (media.isNotEmpty() && mediaType.isNotEmpty()) put("mediaType", mediaType)
        if (code.isNotEmpty()) put("code", code)
        if (adminOnly) put("adminOnly", true)
        if (groupOnly) put("groupOnly", true)
        if (!enabled) put("enabled", false)
    }

    companion object {
        val MEDIA_TYPES = listOf("image", "video", "audio", "document")
        val VARIABLES = listOf("user", "sender", "group", "text", "args", "prefix", "command")

        private val NAME = Regex("^[\\p{L}\\p{N}_-]{1,32}$")
        private val VARIABLE = Regex("\\{\\{\\s*(\\w+)\\s*\\}\\}")
        private val KNOWN = setOf(
            "command", "aliases", "reply", "media", "mediaType", "code", "adminOnly", "groupOnly", "enabled",
        )

        fun fromMap(map: Map<String, Any?>) = DynamicCommand(
            command = map.text("command"),
            aliases = map["aliases"].asList().map { it.toString() },
            reply = map.text("reply"),
            media = map.text("media"),
            mediaType = map.text("mediaType"),
            code = map.text("code"),
            adminOnly = map.flag("adminOnly"),
            groupOnly = map.flag("groupOnly"),
            enabled = map["enabled"] != false,
            extra = map.filterKeys { it !in KNOWN },
        )

        fun parseList(json: String): List<DynamicCommand> {
            val entries = requireNotNull(Json.parse(json) as? List<*>) { "O arquivo deve conter uma lista." }
            return entries.map { fromMap(requireNotNull(it.asObject()) { "Cada comando deve ser um objeto." }) }
        }

        fun writeList(commands: List<DynamicCommand>): String =
            Json.write(commands.map { it.toMap() }, pretty = true) + "\n"

        /** Substitui as variáveis de uma vez só, como a Iris faz; as desconhecidas ficam como estão. */
        fun preview(template: String, values: Map<String, String>): String =
            VARIABLE.replace(template) { values[it.groupValues[1].lowercase()] ?: it.value }

        /** Um nome não pode aparecer em dois comandos ativos: a Iris descarta o segundo. */
        fun duplicates(commands: List<DynamicCommand>): List<String> =
            commands.filter { it.enabled }.flatMap { it.names.distinct() }
                .groupingBy { it }.eachCount().filterValues { it > 1 }.keys.toList()
    }
}
