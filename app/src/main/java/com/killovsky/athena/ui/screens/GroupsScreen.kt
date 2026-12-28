package com.killovsky.athena.ui.screens

import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.core.asObject
import com.killovsky.athena.core.flag
import com.killovsky.athena.core.objects
import com.killovsky.athena.core.text
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.card
import com.killovsky.athena.ui.choose
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.confirm
import com.killovsky.athena.ui.copy
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.heading
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.row
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toast
import com.killovsky.athena.ui.toggle
import com.killovsky.athena.ui.value

class GroupsScreen(host: MainActivity) : Screen(host) {
    override val title = "Grupos"
    override val actions get() = listOf("↻" to { groups = null; refresh() })

    private var groups: List<Map<String, Any?>>? = null

    override fun createView(): View = with(host) {
        val page = column(padding = 16)
        val current = groups
        if (current == null) {
            page.add(label("Carregando…", muted = true))
            load({ client.json("groups").objects("groups") }) { groups = it; refresh() }
        } else if (current.isEmpty()) {
            page.add(label("A Íris ainda não registrou nenhum grupo.", muted = true))
        } else {
            current.forEach { group ->
                val id = group.text("id")
                page.add(card(group.text("name").ifEmpty { id }, id) { push(GroupScreen(host, id)) })
            }
        }
        scrolling(page)
    }
}

private val FEATURES = listOf(
    "leveling" to "Níveis",
    "welcome" to "Boas-vindas",
    "farewell" to "Despedida",
    "antilink" to "Anti-link",
    "antispam" to "Anti-spam",
    "muteall" to "Silenciar todos",
)

class GroupScreen(host: MainActivity, private val id: String) : Screen(host) {
    override var title = "Grupo"
        private set

    private var group: Map<String, Any?>? = null

    override fun createView(): View = with(host) {
        val page = column(padding = 16)
        val data = group
        if (data == null) {
            page.add(label("Carregando…", muted = true))
            load({ client.json("group", mapOf("chatId" to id))["group"].asObject().orEmpty() }) {
                group = it
                this@GroupScreen.title = it.text("name")
                host.render()
            }
            return scrolling(page)
        }

        page.add(label(data.text("description"), muted = true))
        page.add(row(
            button("Mensagens", Tone.PLAIN) { push(MessagesScreen(host, id)) },
            button("Link de convite", Tone.PLAIN) { invite() },
        ))

        page.add(heading("Recursos"))
        val features = data["features"].asObject().orEmpty()
        FEATURES.forEach { (key, name) ->
            page.add(toggle(name, features.flag(key)) { enabled ->
                update(mapOf("feature" to key, "enabled" to enabled))
            })
        }
        page.add(toggle("Ignorar este grupo", features.flag("ignore_group")) { update(mapOf("ignore_group" to it)) })

        val prefix = field("Prefixo", data.text("prefix"))
        val language = field("Idioma", data.text("lang"))
        val subject = field("Nome do grupo", data.text("name"))
        val description = field("Descrição", data.text("description"), lines = 3)
        page.add(heading("Ajustes"))
        page.add(row(prefix, button("Salvar prefixo", Tone.PLAIN) { update(mapOf("prefix" to prefix.value)) }))
        page.add(row(language, button("Salvar idioma", Tone.PLAIN) { update(mapOf("lang" to language.value)) }))
        page.add(subject)
        page.add(description)
        page.add(button("Alterar nome e descrição no WhatsApp", Tone.PLAIN) {
            host.confirm("Alterar grupo", "Aplicar o novo nome e a descrição?") {
                run("groupSettings", mapOf("subject" to subject.value, "desc" to description.value))
            }
        })

        val members = data.objects("members")
        page.add(heading("Membros (${members.size})"))
        members.forEach { member ->
            val user = member.text("id")
            val role = if (member["admin"] != null) " · admin" else ""
            page.add(card(member.text("name").ifEmpty { user.substringBefore('@') } + role) { manage(user) })
        }
        scrolling(page)
    }

    private fun update(change: Map<String, Any?>) = run("groupUpdate", change)

    private fun run(action: String, params: Map<String, Any?>) {
        load({ client.json(action, mapOf("chatId" to id) + params) }, onError = {
            host.confirm("Não aplicado", it.message.orEmpty(), "OK") {}
            group = null
            refresh()
        }) {
            host.toast("Aplicado")
            group = null
            refresh()
        }
    }

    private fun invite() {
        load({ client.json("inviteLink", mapOf("chatId" to id)).text("link") }) { link ->
            if (link.isEmpty() || link == "null") return@load host.toast("O bot precisa ser admin")
            host.choose(link, listOf("Copiar link", "Revogar e gerar outro")) {
                if (it == 0) host.copy(link) else host.confirm("Revogar", "O link atual deixará de funcionar.") {
                    run("inviteReset", emptyMap())
                }
            }
        }
    }

    private fun manage(user: String) {
        val actions = listOf("promote" to "Promover a admin", "demote" to "Remover cargo", "remove" to "Remover do grupo")
        host.choose(user.substringBefore('@'), actions.map { it.second } + listOf("Ver perfil", "Copiar ID")) { choice ->
            when (choice) {
                in actions.indices -> host.confirm(actions[choice].second, user) {
                    run(actions[choice].first, mapOf("userId" to user))
                }
                actions.size -> host.push(ActionScreen(host, "profile", mapOf("userId" to user)))
                else -> host.copy(user)
            }
        }
    }
}
