package com.killovsky.athena.ui.screens

import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.data.Session
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.card
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.heading
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.scrolling

class HomeScreen(host: MainActivity) : Screen(host) {
    override val title = "Central da Íris"

    override fun createView(): View = with(host) {
        val status = label("Consultando o servidor…", muted = true)
        val page = column(padding = 16)
        val profile = Session.profile
        page.add(card(profile?.name?.ifEmpty { "Íris" } ?: "Íris", profile?.url.orEmpty()) { push(ConnectScreen(host)) })
        page.add(status, spacing = 16)
        page.add(heading("Atalhos"))
        listOf(
            Triple("Painel web", "Grupos e conversas no painel da própria Íris") { push(WebScreen.page(host, "/dashboard")) },
            Triple("Athena", "Ouça mensagens e responda comandos") { push(AthenaScreen(host)) },
            Triple("Enviar mensagem", "Texto ou arquivo para qualquer conversa") { push(MessagesScreen(host)) },
            Triple("Terminal web", "O terminal completo da Íris") { push(WebScreen.page(host, "/terminal")) },
        ).forEach { (name, description, open) -> page.add(card(name, description) { open() }) }

        load({ client.json("stats") }, onError = { status.text = "Sem resposta: ${it.message}" }) { stats ->
            status.text = describe(stats)
        }
        scrolling(page)
    }

    private fun describe(stats: Map<String, Any?>): String = stats
        .filterKeys { it != "ok" }
        .entries.joinToString("\n") { "${it.key}: ${it.value}" }
        .ifEmpty { "Servidor no ar." }
}
