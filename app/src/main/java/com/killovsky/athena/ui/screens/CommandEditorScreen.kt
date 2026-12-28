package com.killovsky.athena.ui.screens

import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.killovsky.athena.MainActivity
import com.killovsky.athena.bot.ScriptRunner
import com.killovsky.athena.core.DynamicCommand
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.alert
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.choose
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.confirm
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.rounded
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toast
import com.killovsky.athena.ui.toggle
import com.killovsky.athena.ui.value
import com.killovsky.athena.R

private val SAMPLE = mapOf(
    "user" to "Ana", "sender" to "5511999999999", "group" to "123@g.us", "text" to "!cmd um dois",
    "args" to "um dois", "prefix" to "!", "command" to "cmd",
)

class CommandEditorScreen(
    host: MainActivity,
    private val book: CommandBook,
    /** Posição no arquivo, ou null para um comando novo. */
    private val index: Int?,
    private var draft: DynamicCommand,
) : Screen(host) {
    override val title get() = if (index == null) "Novo comando" else "!${draft.command}"

    /** Lê o formulário atual para [draft]; preenchido por createView. */
    private var capture: () -> Unit = {}

    override fun createView(): View = with(host) {
        val name = field("nome (sem prefixo)", draft.command)
        val aliases = field("apelidos, separados por vírgula", draft.aliases.joinToString(", "))
        val reply = field("Resposta", draft.reply, lines = 4)
        val preview = label("", muted = true).apply {
            background = rounded(R.color.surface)
            setPadding(24, 16, 24, 16)
        }
        val media = field("Mídia: URL ou caminho no servidor", draft.media)
        var mediaType = draft.mediaType
        val mediaTypeButton = button(mediaTypeLabel(mediaType), Tone.PLAIN) {}
        mediaTypeButton.setOnClickListener {
            val options = listOf("") + DynamicCommand.MEDIA_TYPES
            choose("Tipo de mídia", options.map(::mediaTypeLabel)) {
                mediaType = options[it]
                mediaTypeButton.text = mediaTypeLabel(mediaType)
            }
        }
        val code = field("return 'texto';  // JavaScript: ctx.args, ctx.pushName…", draft.code, lines = 4)
        val adminOnly = toggle("Somente administradores", draft.adminOnly)
        val groupOnly = toggle("Somente em grupos", draft.groupOnly)
        val enabled = toggle("Ativo", draft.enabled)

        capture = {
            draft = draft.copy(
                command = name.value.trim(),
                aliases = aliases.value.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                reply = reply.value,
                media = media.value.trim(),
                mediaType = mediaType,
                code = code.value,
                adminOnly = adminOnly.isChecked,
                groupOnly = groupOnly.isChecked,
                enabled = enabled.isChecked,
            )
        }

        fun updatePreview() {
            preview.text = "Prévia:\n" + DynamicCommand.preview(reply.value, SAMPLE)
        }
        reply.addTextChangedListener(afterChange(::updatePreview))
        updatePreview()

        val page = column(padding = 16)
        listOf(label("Nome", bold = true), name, aliases, label("Resposta", bold = true), variables(reply), reply, preview)
            .forEach { page.add(it) }
        if (!book.supportsMedia) page.add(label("Para sortear respostas, separe-as com uma linha ---", muted = true))
        listOf(label("Mídia (opcional)", bold = true), media, mediaTypeButton).forEach { page.add(it) }
        val note = when {
            !book.supportsMedia -> "Roda neste aparelho, sem rede, com 3 s de limite. Substitui a resposta."
            book.allowCode -> "Roda isolado na Íris, com 1 s de limite."
            else -> "Desligado no servidor."
        }
        page.add(label("Código JavaScript (opcional). $note", bold = true))
        page.add(code)
        if (!book.supportsMedia) page.add(button("Testar código", Tone.PLAIN) { test(code.value) })
        listOf(adminOnly, groupOnly, enabled).forEach { page.add(it) }
        page.add(button("Salvar") { save() })
        if (index != null) page.add(button("Duplicar", Tone.PLAIN) { duplicate() })
        if (index != null) page.add(button("Excluir comando", Tone.DANGER) { delete() })
        scrolling(page)
    }

    override fun detach() {
        capture()
        super.detach()
    }

    private fun mediaTypeLabel(type: String) = if (type.isEmpty()) "Tipo: automático" else "Tipo: $type"

    /** Botões que inserem {{variável}} na posição do cursor. */
    private fun variables(target: EditText): View = with(host) {
        val bar = LinearLayout(this)
        DynamicCommand.VARIABLES.forEach { variable ->
            bar.addView(button("{{$variable}}", Tone.PLAIN) {
                val position = target.selectionStart.coerceAtLeast(0)
                target.text.insert(position, "{{$variable}}")
            })
        }
        HorizontalScrollView(this).apply { addView(bar) }
    }

    private fun afterChange(action: () -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(text: Editable?) = action()
    }

    private fun save() {
        capture()
        val updated = book.commands.toMutableList()
        if (index == null) updated.add(draft) else updated[index] = draft
        val problem = draft.problem()
            ?: book.problem(draft)
            ?: DynamicCommand.duplicates(updated).firstOrNull { it in draft.names }
                ?.let { "O nome “$it” já está em outro comando." }
        if (problem != null) return host.alert("Revise o comando", problem)
        commit(updated)
    }

    private fun test(code: String) {
        if (code.isBlank()) return host.toast("Escreva o código primeiro")
        val values = SAMPLE + mapOf("args" to listOf("um", "dois"), "pushName" to "Ana")
        val runner = ScriptRunner(host.applicationContext)
        load({ runner.run(code, values) }, onError = { host.alert("Erro no código", it.message.orEmpty()) }) {
            host.alert("Resultado", it.ifEmpty { "(vazio)" })
        }
    }

    private fun duplicate() {
        capture()
        val copy = draft.copy(command = draft.command.take(26) + "_copia", aliases = emptyList())
        host.pop()
        host.push(CommandEditorScreen(host, book, null, copy))
    }

    private fun delete() {
        host.confirm("Excluir", "Apagar !${draft.command}?", "Excluir") {
            commit(book.commands.filterIndexed { position, _ -> position != index })
        }
    }

    private fun commit(updated: List<DynamicCommand>) {
        load({ book.save(updated) }) {
            host.toast("Salvo")
            host.pop()
        }
    }
}
