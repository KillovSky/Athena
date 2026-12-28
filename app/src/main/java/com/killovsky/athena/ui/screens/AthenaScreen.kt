package com.killovsky.athena.ui.screens

import com.killovsky.athena.core.bot.BotConfig
import android.text.InputType
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.bot.BotService
import com.killovsky.athena.bot.BotStatus
import com.killovsky.athena.data.BotStore
import com.killovsky.athena.data.ProfileStore
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.card
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.copy
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.heading
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toast
import com.killovsky.athena.ui.toggle
import com.killovsky.athena.ui.value

/** Liga o módulo de comandos e mostra o que ele está fazendo. */
class AthenaScreen(host: MainActivity) : Screen(host) {
    override val title = "Athena"
    override val needsSession = false

    override fun createView(): View = with(host) {
        val status = label("", size = 16f, bold = true)
        val history = label("", size = 12f, muted = true)
        val power = button("") { togglePower() }

        fun update() {
            status.text = BotStatus.state
            history.text = BotStatus.history().joinToString("\n").ifEmpty { "Nada por enquanto." }
            power.text = if (BotStatus.running) "Parar de ouvir" else "Começar a ouvir"
        }
        BotStatus.listener = { runOnUiThread(::update) }
        update()

        val page = column(padding = 16)
        val copyLog = button("Copiar registro", Tone.PLAIN) { copy(BotStatus.history().joinToString("\n")) }
        page.add(label("A Athena ouve as mensagens da Íris e responde aos comandos, como um parceiro.", muted = true))
        page.add(status)
        page.add(power)
        page.add(card("Meus comandos", "Respostas executadas por este aparelho") {
            push(CommandsScreen(host, onDevice = true))
        })
        page.add(card("Comandos na Íris", "Gravados no servidor (dynamic-commands)") { openServerCommands() })
        page.add(card("Ajustes", "Prefixos, donos, fromMe e permissões") { push(BotSettingsScreen(host)) })
        page.add(button("Permitir execução em segundo plano", Tone.PLAIN) { openBatterySettings() })
        page.add(label("Comandos embutidos: atmenu, atping, atenv, atgrupo e atapi (dono).", muted = true))
        page.add(heading("Atividade"))
        page.add(history)
        page.add(copyLog)
        scrolling(page)
    }

    override fun detach() {
        BotStatus.listener = null
        super.detach()
    }

    private fun togglePower() {
        if (BotStatus.running) return BotService.stop(host)
        if (ProfileStore(host).active()?.sealedPassword.isNullOrEmpty()) {
            host.toast("Salve uma conexão com a senha primeiro")
            return host.push(ConnectScreen(host))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            host.requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 30)
        }
        BotService.start(host)
    }

    private fun openServerCommands() {
        if (com.killovsky.athena.data.Session.client == null) return host.toast("Conecte-se a uma Íris primeiro")
        host.push(CommandsScreen(host, onDevice = false))
    }

    private fun openBatterySettings() {
        try {
            host.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (error: ActivityNotFoundException) {
            host.toast("Ajuste não disponível neste aparelho")
        }
    }
}

class BotSettingsScreen(host: MainActivity) : Screen(host) {
    override val title = "Ajustes da Athena"
    override val needsSession = false

    override fun createView(): View = with(host) {
        val store = BotStore(this)
        val config = store.config
        val prefixes = field("Prefixos, separados por espaço", config.prefixes.joinToString(" "))
        val owners = field("Donos: números com DDI, separados por vírgula", config.owners.joinToString(", "))
        val unknown = toggle("Avisar quando o comando não existir", config.unknownReply)
        val fromMe = toggle("Atender o próprio número (fromMe)", config.fromMe)
        val admin = toggle("!atapi pode executar ações admin", config.allowAdmin)
        val exec = toggle("!atapi pode executar comandos no servidor (exec)", config.allowExec)

        val cooldown = field("Segundos (0 desliga)", config.cooldownSeconds.toString(), type = InputType.TYPE_CLASS_NUMBER)

        val page = column(padding = 16)
        page.add(label("Prefixos", bold = true))
        page.add(prefixes)
        page.add(label("Donos", bold = true))
        page.add(owners)
        page.add(label("Intervalo entre comandos por pessoa", bold = true))
        page.add(cooldown)
        listOf(unknown, fromMe).forEach { page.add(it) }
        page.add(label(
            "Com fromMe, mensagens do número da Íris também viram comandos. Se a Íris repetir texto de " +
                "outra pessoa, ele pode acionar a Athena como se fosse você.",
            muted = true,
        ))
        listOf(admin, exec).forEach { page.add(it) }
        page.add(button("Salvar") {
            store.config = config.copy(
                prefixes = prefixes.value.split(Regex("\\s+")).filter { it.isNotEmpty() }.ifEmpty { BotConfig().prefixes },
                owners = owners.value.split(',').map { owner -> owner.filter { it.isDigit() } }.filter { it.isNotEmpty() },
                unknownReply = unknown.isChecked,
                fromMe = fromMe.isChecked,
                allowAdmin = admin.isChecked,
                allowExec = exec.isChecked,
                cooldownSeconds = cooldown.value.toIntOrNull() ?: 0,
            )
            toast("Salvo")
            host.pop()
        })
        scrolling(page)
    }
}
