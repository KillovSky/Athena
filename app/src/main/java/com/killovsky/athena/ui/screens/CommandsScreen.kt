package com.killovsky.athena.ui.screens

import android.content.Intent
import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.core.CommandStore
import com.killovsky.athena.core.DynamicCommand
import com.killovsky.athena.core.bot.Bot
import com.killovsky.athena.data.BotStore
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.alert
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.card
import com.killovsky.athena.ui.choose
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.confirm
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.row
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toast
import com.killovsky.athena.ui.toggle
import com.killovsky.athena.ui.value

/** Lista de comandos que o editor altera, no servidor ou no aparelho. */
abstract class CommandBook {
    var commands: List<DynamicCommand> = emptyList()
        protected set
    var loaded = false
        protected set

    /** Se os campos de mídia e código fazem sentido aqui. */
    abstract val supportsMedia: Boolean
    open val allowCode: Boolean get() = false
    abstract val description: String

    abstract fun reload(): CommandBook

    abstract fun save(updated: List<DynamicCommand>)

    /** Problema específico deste destino, além da validação comum. */
    open fun problem(command: DynamicCommand): String? = null
}

class ServerCommandBook(private val store: CommandStore) : CommandBook() {
    private var path = ""
    private var revision = ""
    override var allowCode = false
        private set
    override val supportsMedia = true
    override val description get() = "Arquivo: $path\nA Íris relê o arquivo em até 30 segundos."

    override fun reload(): CommandBook {
        val settings = store.settings()
        val file = store.load(settings.path)
        path = settings.path
        allowCode = settings.allowCode
        commands = file.commands
        revision = file.revision
        loaded = true
        return this
    }

    override fun save(updated: List<DynamicCommand>) {
        revision = store.save(path, updated, revision)
        commands = updated
    }
}

class DeviceCommandBook(private val store: BotStore) : CommandBook() {
    override val supportsMedia = false
    override val description = "Guardados neste aparelho. Valem na hora, enquanto a Athena estiver ouvindo."

    override fun reload(): CommandBook {
        commands = store.commands
        loaded = true
        return this
    }

    override fun save(updated: List<DynamicCommand>) {
        updated.forEach { command ->
            (command.problem() ?: problem(command))?.let { error("${command.command}: $it") }
        }
        store.commands = updated
        commands = updated
    }

    override fun problem(command: DynamicCommand): String? = when {
        command.names.any { it in Bot.BUILT_IN_NAMES } -> "Esse nome é de um comando embutido."
        else -> null
    }
}

private val TEMPLATES = listOf(
    DynamicCommand("oi", reply = "Olá, {{user}}!"),
    DynamicCommand("regras", reply = "Regras do grupo:\n1. Respeito\n2. Sem spam", groupOnly = true),
    DynamicCommand("eco", reply = "{{args}}"),
    DynamicCommand("aviso", reply = "Aviso de {{user}}: {{args}}", adminOnly = true, groupOnly = true),
    DynamicCommand("dado", code = "return 'Saiu ' + (1 + Math.floor(Math.random() * 6));"),
)

class CommandsScreen(host: MainActivity, private val onDevice: Boolean) : Screen(host) {
    override val title = if (onDevice) "Meus comandos" else "Comandos na Íris"
    override val needsSession = !onDevice
    override val actions get() = listOf("＋" to ::newCommand)

    private var book: CommandBook? = null
    private var filter = ""

    override fun createView(): View = with(host) {
        val page = column(padding = 16)
        val current = book
        if (current == null || !current.loaded) {
            page.add(label("Lendo os comandos…", muted = true))
            page.add(button("Tentar de novo", Tone.PLAIN) { refresh() })
            load({ createBook().reload() }) { book = it; refresh() }
            return scrolling(page)
        }

        page.add(label(current.description, muted = true))
        if (current.supportsMedia && !current.allowCode) {
            page.add(label("O campo “código” está desligado (dynamicCommands.allowCode).", muted = true))
        }
        val search = field("Filtrar por nome", filter)
        page.add(search)
        page.add(row(
            button("Filtrar", Tone.PLAIN) { filter = search.value.trim().lowercase(); refresh() },
            button("Modelos", Tone.PLAIN) { chooseTemplate(current) },
        ))
        page.add(row(
            button("Importar", Tone.PLAIN) { import(current) },
            button("Exportar", Tone.PLAIN) { export(current) },
            button("Recarregar", Tone.PLAIN) { book = null; refresh() },
        ))

        val repeated = DynamicCommand.duplicates(current.commands)
        if (repeated.isNotEmpty()) page.add(label("Nomes repetidos: ${repeated.joinToString()}", bold = true))
        if (current.commands.isEmpty()) page.add(label("Nenhum comando ainda. Toque em ＋ para criar.", muted = true))

        current.commands.withIndex()
            .filter { (_, command) -> filter.isEmpty() || command.names.any { filter in it } }
            .forEach { (index, command) -> page.add(commandCard(current, index, command)) }
        scrolling(page)
    }

    private fun createBook(): CommandBook =
        if (onDevice) DeviceCommandBook(BotStore(host.applicationContext)) else ServerCommandBook(CommandStore(client))

    private fun commandCard(current: CommandBook, index: Int, command: DynamicCommand): View = with(host) {
        val summary = command.reply.ifEmpty { command.media.ifEmpty { "código" } }.take(90)
        val name = (listOf(command.command) + command.aliases).joinToString(" · ")
        card("!$name", summary) { push(CommandEditorScreen(host, current, index, command)) }.apply {
            addView(toggle("Ativo", command.enabled) { enabled ->
                val updated = current.commands.toMutableList().also { it[index] = command.copy(enabled = enabled) }
                persist(current, updated)
            })
        }
    }

    private fun newCommand() {
        val current = book?.takeIf { it.loaded } ?: return host.toast("Aguarde a leitura do arquivo")
        host.push(CommandEditorScreen(host, current, null, DynamicCommand("")))
    }

    private fun chooseTemplate(current: CommandBook) {
        host.choose("Começar de um modelo", TEMPLATES.map { "!${it.command}" }) {
            host.push(CommandEditorScreen(host, current, null, TEMPLATES[it]))
        }
    }

    private fun persist(current: CommandBook, updated: List<DynamicCommand>) {
        load({ current.save(updated) }, onError = {
            host.alert("Não foi salvo", it.message.orEmpty())
            book = null
            refresh()
        }) {
            host.toast("Salvo")
            refresh()
        }
    }

    private fun export(current: CommandBook) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, DynamicCommand.writeList(current.commands))
        host.startActivity(Intent.createChooser(send, "Exportar comandos"))
    }

    /** Importa uma lista JSON; comandos de mesmo nome são substituídos. */
    private fun import(current: CommandBook) {
        val input = host.field("Cole aqui a lista em JSON", lines = 6)
        android.app.AlertDialog.Builder(host)
            .setTitle("Importar comandos")
            .setView(input)
            .setPositiveButton("Continuar") { _, _ ->
                runCatching { DynamicCommand.parseList(input.value) }
                    .onFailure { host.alert("JSON inválido", it.message.orEmpty()) }
                    .onSuccess { incoming ->
                        val names = incoming.map { it.command.lowercase() }.toSet()
                        val merged = current.commands.filterNot { it.command.lowercase() in names } + incoming
                        host.confirm("Importar", "Gravar ${incoming.size} comando(s)?") {
                            persist(current, merged)
                        }
                    }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
