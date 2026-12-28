package com.killovsky.athena.ui.screens

import android.graphics.Typeface
import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.R
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.asList
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.choose
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.confirm
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.heading
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.rounded
import com.killovsky.athena.ui.row
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toast
import com.killovsky.athena.ui.value

private val MODES = listOf("shell", "node", "repl")

class ServerScreen(host: MainActivity) : Screen(host) {
    override val title = "Servidor"

    private var mode = MODES.first()
    private var command = ""
    private var output = ""
    private var capture: () -> Unit = {}

    override fun createView(): View = with(host) {
        val input = field("Comando", command, lines = 3)
        capture = { command = input.value }
        val page = column(padding = 16)

        page.add(row(
            button("Estado", Tone.PLAIN) { capture(); show { pretty(client.json("stats")) } },
            button("Logs", Tone.PLAIN) { capture(); showLogs() },
            button("IPs", Tone.PLAIN) { capture(); show { pretty(client.json("ips")) } },
        ))
        page.add(row(
            button("Ajustes web", Tone.PLAIN) { push(WebScreen.page(host, "/config")) },
            button("Liberar IPs", Tone.DANGER) {
                capture()
                confirm("Liberar IPs", "Desbloquear todos os endereços?") {
                    show { pretty(client.json("ipsClear")) }
                }
            },
        ))

        page.add(heading("Terminal"))
        page.add(label("Executa no computador da Íris, com as permissões dela.", muted = true))
        page.add(button("Modo: $mode", Tone.PLAIN) {
            capture()
            choose("Modo de execução", MODES) { mode = MODES[it]; refresh() }
        })
        page.add(input)
        page.add(button("Executar", Tone.DANGER) { capture(); execute() })

        if (output.isNotEmpty()) {
            page.add(label(output, size = 12f).apply {
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
                background = rounded(R.color.surface)
                setPadding(24, 24, 24, 24)
            })
        }
        scrolling(page)
    }

    override fun detach() {
        capture()
        super.detach()
    }

    private fun pretty(value: Any?) = Json.write(value, pretty = true)

    private fun show(work: () -> String) {
        load(work) {
            output = it.ifEmpty { "(sem saída)" }.takeLast(40_000)
            refresh()
        }
    }

    private fun showLogs() = show { client.json("logs")["logs"].asList().joinToString("\n") { it.toString() } }

    private fun execute() {
        if (command.isBlank()) return host.toast("Digite um comando")
        show {
            val result = client.exec(command, mode)
            "${result.output}\n[saída ${result.exitCode}]"
        }
    }
}
