package com.killovsky.athena.core

/** Uma ação da API, conforme assets/endpoints.json. */
data class Action(
    val name: String,
    val method: String,
    val path: String,
    val required: List<String>,
    val optional: List<String>,
    val permission: String?,
    val group: String,
    val description: String,
) {
    /** Ações que alteram grupos, contas ou o servidor pedem confirmação. */
    val isSensitive: Boolean get() = permission != null
}

class Catalog(json: String) {
    val actions: List<Action> = Json.parseObject(json).map { (name, value) ->
        val spec = requireNotNull(value.asObject()) { "ação inválida: $name" }
        Action(
            name = name,
            method = spec.text("method"),
            path = spec.text("path"),
            required = spec["required"].asList().map { it.toString() },
            optional = spec["optional"].asList().map { it.toString() },
            permission = spec["permission"] as? String,
            group = spec.text("group"),
            description = spec.text("description"),
        )
    }

    operator fun get(name: String): Action =
        requireNotNull(actions.find { it.name == name }) { "Ação desconhecida: $name" }
}
