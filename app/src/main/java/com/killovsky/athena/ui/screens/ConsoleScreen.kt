package com.killovsky.athena.ui.screens

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import com.killovsky.athena.MainActivity
import com.killovsky.athena.core.Action
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.Params
import com.killovsky.athena.data.Session
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.alert
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.card
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.confirm
import com.killovsky.athena.ui.copy
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.heading
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.rounded
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toggle
import com.killovsky.athena.ui.value
import com.killovsky.athena.R

/** Todas as ações da API, agrupadas como no catálogo. */
class ConsoleScreen(host: MainActivity) : Screen(host) {
    override val title = "Console da API"

    private var filter = ""

    override fun createView(): View = with(host) {
        val page = column(padding = 16)
        val results = column()
        val search = field("Buscar ação", filter)

        fun fill() {
            filter = search.value.trim()
            results.removeAllViews()
            Session.catalog(host).actions
                .filter { it.name.contains(filter, true) || it.description.contains(filter, true) }
                .groupBy { it.group }
                .forEach { (group, actions) ->
                    results.add(heading(group))
                    actions.forEach { action -> results.add(actionCard(action)) }
                }
        }

        page.add(search)
        page.add(button("Buscar", Tone.PLAIN) { fill() })
        page.add(results)
        fill()
        scrolling(page)
    }

    private fun actionCard(action: Action): View = with(host) {
        val mark = if (action.isSensitive) " ⚠" else ""
        card(action.name + mark, action.description) { push(ActionScreen(host, action.name)) }
    }
}

/** Formulário gerado a partir dos parâmetros de uma ação. */
class ActionScreen(
    host: MainActivity,
    private val name: String,
    initial: Map<String, String> = emptyMap(),
) : Screen(host) {
    override val title get() = name

    private val values = HashMap(initial)
    private var response = ""
    private var capture: () -> Unit = {}

    override fun createView(): View = with(host) {
        val action = Session.catalog(host)[name]
        val inputs = LinkedHashMap<String, View>()
        val page = column(padding = 16)
        page.add(label(action.description))
        page.add(label("${action.method} ${action.path}", muted = true))

        (action.required + action.optional).forEach { key ->
            val caption = if (key in action.required) "$key *" else key
            val input: View = if (Params.isBoolean(key) && key in action.required) {
                toggle(caption, values[key] == "true")
            } else {
                val hint = if (Params.isBoolean(key)) "true ou false" else caption
                field(hint, values[key].orEmpty(), lines = if (key in LONG_FIELDS) 3 else 1)
            }
            if (input is EditText) page.add(label(caption, size = 13f, muted = true), spacing = 2)
            inputs[key] = input
            page.add(input)
        }
        val extra = field("Campos extras em JSON (opcional)", values[EXTRA].orEmpty(), lines = 2)
        page.add(extra)

        capture = {
            inputs.forEach { (key, input) ->
                values[key] = if (input is Switch) input.isChecked.toString() else (input as EditText).value
            }
            values[EXTRA] = extra.value
        }

        page.add(button("Executar", if (action.isSensitive) Tone.DANGER else Tone.PRIMARY) { submit(action) })

        if (response.isNotEmpty()) {
            page.add(heading("Resposta"))
            page.add(label(response, size = 12f).apply {
                setTextIsSelectable(true)
                background = rounded(R.color.surface)
                setPadding(24, 24, 24, 24)
            })
            page.add(button("Copiar resposta", Tone.PLAIN) { copy(response) })
        }
        scrolling(page)
    }

    override fun detach() {
        capture()
        super.detach()
    }

    private fun submit(action: Action) {
        capture()
        val params = runCatching {
            val typed = LinkedHashMap<String, Any?>()
            (action.required + action.optional).forEach { key ->
                Params.convert(key, values[key].orEmpty())?.let { typed[key] = it }
            }
            val extra = values[EXTRA].orEmpty()
            if (extra.isNotBlank()) typed.putAll(Json.parseObject(extra))
            typed
        }.getOrElse { return host.alert("Parâmetros inválidos", it.message.orEmpty()) }

        if (action.isSensitive) {
            host.confirm(name, "${action.description}\n\nExecutar no servidor?", "Executar") { run(params) }
        } else {
            run(params)
        }
    }

    private fun run(params: Map<String, Any?>) {
        load({
            val reply = client.call(name, params)
            val text = reply.text()
            when {
                "json" in reply.contentType -> Json.write(Json.parse(text), pretty = true)
                name == "media" -> "Arquivo ${reply.contentType}, ${reply.body.size} bytes."
                else -> text
            }.take(MAX_SHOWN)
        }) {
            response = it
            refresh()
        }
    }

    private companion object {
        const val EXTRA = "__extra"
        const val MAX_SHOWN = 40_000
        val LONG_FIELDS = setOf("text", "body", "desc", "description", "command", "mediaBase64", "caption", "newText")
    }
}
