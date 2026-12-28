package com.killovsky.athena.bot

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** O que o serviço está fazendo, para a tela acompanhar. */
object BotStatus {
    private const val HISTORY = 100

    /** Lista imutável trocada a cada registro: evita addFirst/removeLast, que no Android 15 são métodos novos do Java. */
    @Volatile
    private var entries = emptyList<String>()

    @Volatile
    var running = false
        private set

    @Volatile
    var state = "Parada"
        private set

    /** Chamado em qualquer thread a cada mudança. */
    @Volatile
    var listener: (() -> Unit)? = null

    fun update(isRunning: Boolean, description: String) {
        running = isRunning
        state = description
        listener?.invoke()
    }

    fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        synchronized(this) { entries = (listOf("$time  $message") + entries).take(HISTORY) }
        listener?.invoke()
    }

    /** Do mais recente para o mais antigo. */
    fun history(): List<String> = entries
}
