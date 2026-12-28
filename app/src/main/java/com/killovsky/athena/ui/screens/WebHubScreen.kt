package com.killovsky.athena.ui.screens

import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.data.Favorites
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.card
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.heading
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toast
import com.killovsky.athena.ui.value

private class Page(val path: String, val name: String, val description: String)

/** Todas as páginas servidas pelo plugin de terminal, mais os favoritos e o endereço livre. */
private val PAGES = listOf(
    Page("/home", "Início", "Página de entrada"),
    Page("/dashboard", "Painel", "Conversas e grupos"),
    Page("/terminal", "Terminal", "Shell, Node e REPL"),
    Page("/logs", "Logs", "Registro em tempo real"),
    Page("/config", "Configuração", "Ajustes da Íris e do terminal"),
    Page("/command-generator", "Gerador de comandos", "Modelos de comandos em TypeScript"),
    Page("/stats", "Estatísticas", "Uso do servidor"),
    Page("/api-docs", "Documentação da API", "Rotas e exemplos"),
    Page("/legacy/", "Interface clássica", "Versão anterior do painel"),
    Page("/login", "Login web", "Tela de acesso"),
    Page("/blocked", "Bloqueio", "Aviso exibido a IPs bloqueados"),
    Page("/hacked", "Página-isca", "Exibida a invasores"),
)

class WebHubScreen(host: MainActivity) : Screen(host) {
    override val title = "Páginas da Íris"

    override fun createView(): View = with(host) {
        val page = column(padding = 16)
        PAGES.forEach { entry ->
            page.add(card(entry.name, entry.description) { push(WebScreen.page(host, entry.path)) })
        }

        page.add(heading("Favoritos"))
        val favorites = Favorites(host).all()
        if (favorites.isEmpty()) page.add(label("Toque em ☆ numa página aberta para guardá-la aqui.", muted = true))
        favorites.forEach { url -> page.add(card(url) { push(WebScreen(host, url)) }) }

        page.add(heading("Abrir endereço"))
        val address = field("https://…")
        page.add(address)
        page.add(button("Abrir") {
            val text = address.value.trim()
            when {
                text.isEmpty() -> toast("Digite um endereço")
                "://" !in text -> push(WebScreen(host, "https://$text"))
                text.startsWith("http") -> push(WebScreen(host, text))
                else -> toast("Apenas endereços http e https")
            }
        })
        scrolling(page)
    }
}
