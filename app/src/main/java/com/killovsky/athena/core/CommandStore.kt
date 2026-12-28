package com.killovsky.athena.core

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class CommandFile(val commands: List<DynamicCommand>, val revision: String)

/**
 * Lê e grava o arquivo de comandos dinâmicos no servidor. A Iris não tem rota própria para isso,
 * então o app usa o /exec no modo node. Os dados viajam em Base64 e nunca viram código.
 */
class CommandStore(private val client: IrisClient) {
    data class Settings(val path: String, val allowCode: Boolean)

    fun settings(): Settings {
        val config = client.json("irisConfig")["config"].asObject().orEmpty()
        val section = config["dynamicCommands"].asObject().orEmpty()
        val path = section.text("path").ifEmpty { config.text("dynamicCommands.path") }
        return Settings(
            path = path.ifEmpty { "databases/dynamic-commands.json" },
            allowCode = section.flag("allowCode") || config.flag("dynamicCommands.allowCode"),
        )
    }

    fun load(path: String): CommandFile {
        val result = run(mapOf("path" to path))
        return CommandFile(DynamicCommand.parseList(result.text("content")), result.text("revision"))
    }

    /** Grava se o arquivo ainda for o mesmo que foi lido; mantém uma cópia .bak. Devolve a nova revisão. */
    fun save(path: String, commands: List<DynamicCommand>, revision: String): String {
        commands.forEach { command -> command.problem()?.let { throw IrisException("${command.command}: $it") } }
        val content = DynamicCommand.writeList(commands)
        val result = run(mapOf("path" to path, "content" to content, "revision" to revision))
        if (result.flag("conflict")) {
            throw IrisException("O arquivo mudou no servidor desde a leitura. Recarregue antes de salvar.")
        }
        return result.text("revision")
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun run(argument: Map<String, Any?>): Map<String, Any?> {
        val payload = Base64.encode(Json.write(argument).toByteArray())
        val result = client.exec(SCRIPT.replace("__PAYLOAD__", payload), mode = "node")
        if (!result.ok) throw IrisException("Falha no servidor: ${result.output.take(300)}")
        return Json.parseObject(result.stdout)
    }

    private companion object {
        val SCRIPT = """
            (() => {
              const fs = process.getBuiltinModule('fs');
              const path = process.getBuiltinModule('path');
              const crypto = process.getBuiltinModule('crypto');
              const input = JSON.parse(Buffer.from('__PAYLOAD__', 'base64').toString('utf8'));
              const file = path.resolve(input.path);
              const digest = (text) => crypto.createHash('sha256').update(text).digest('hex');
              const current = fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : '[]';
              if (input.content === undefined) {
                return JSON.stringify({ content: current, revision: digest(current) });
              }
              if (input.revision !== digest(current)) return JSON.stringify({ conflict: true });
              fs.mkdirSync(path.dirname(file), { recursive: true });
              if (fs.existsSync(file)) fs.copyFileSync(file, file + '.bak');
              fs.writeFileSync(file + '.tmp', input.content);
              fs.renameSync(file + '.tmp', file);
              return JSON.stringify({ revision: digest(input.content) });
            })()
        """.trimIndent()
    }
}
