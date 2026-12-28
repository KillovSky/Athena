package com.killovsky.athena.bot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.killovsky.athena.MainActivity
import com.killovsky.athena.R
import com.killovsky.athena.core.AuthException
import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.core.UrlTransport
import com.killovsky.athena.core.bot.Bot
import com.killovsky.athena.core.bot.EventStream
import com.killovsky.athena.core.bot.StreamState
import com.killovsky.athena.data.BotStore
import com.killovsky.athena.data.Pinning
import com.killovsky.athena.data.ProfileStore
import com.killovsky.athena.data.Session
import java.util.concurrent.Executors

/** Mantém a Athena ouvindo mensagens com o app fechado, até o usuário parar. */
class BotService : Service() {
    private var stream: EventStream? = null
    private var wakeLock: PowerManager.WakeLock? = null

    /** Uma mensagem por vez, fora da thread que lê os eventos. */
    private val worker = Executors.newSingleThreadExecutor()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        foreground("Conectando…")
        if (stream == null) start()
        return START_STICKY
    }

    override fun onDestroy() {
        stream?.let { current -> Thread { current.stop() }.start() }
        stream = null
        worker.shutdownNow()
        wakeLock?.takeIf { it.isHeld }?.release()
        if (BotStatus.running) {
            BotStatus.update(false, "Parada")
            BotStatus.log("Athena parada")
        }
        super.onDestroy()
    }

    private fun start() {
        val profile = ProfileStore(this).active()
        val password = profile?.password().orEmpty()
        if (profile == null || password.isEmpty()) {
            fail("Salve a senha em Conexões para a Athena funcionar.")
            return
        }
        val transport = UrlTransport { Pinning.configure(it, profile.fingerprint) }
        val client = IrisClient(profile.url, profile.username, password, Session.catalog(this), transport)
        val store = BotStore(applicationContext)
        val bot = Bot(client, { store.config }, { store.commands }, BotStatus::log, ScriptRunner(applicationContext)::run)
        val events = EventStream(client, transport)
        stream = events

        // Sem isto o processador dorme e as respostas atrasam.
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "athena:bot").apply { acquire() }

        BotStatus.update(true, "Conectando…")
        Thread {
            try {
                events.run(
                    onState = ::show,
                    onMessage = { data -> if (!worker.isShutdown) worker.execute { answer(bot, data) } },
                )
            } catch (error: AuthException) {
                fail(error.message.orEmpty())
            }
        }.start()
    }

    /** Uma exceção solta na thread do executor derrubaria o app inteiro. */
    private fun answer(bot: Bot, data: Map<String, Any?>) {
        runCatching { bot.handle(data) }.onFailure { BotStatus.log("Erro: ${it.message}") }
    }

    private fun show(state: StreamState) {
        val text = when (state) {
            StreamState.Connecting -> "Conectando…"
            StreamState.Connected -> "Ouvindo mensagens"
            is StreamState.Waiting -> "Sem conexão. Nova tentativa em ${state.seconds}s"
        }
        if (stream == null) return
        BotStatus.update(true, text)
        if (state is StreamState.Waiting) BotStatus.log(state.reason)
        if (state == StreamState.Connected) BotStatus.log("Conectada à Íris")
        notifications().notify(NOTIFICATION, notification(text))
    }

    private fun fail(reason: String) {
        BotStatus.update(false, reason)
        BotStatus.log(reason)
        stopSelf()
    }

    private fun foreground(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "Athena ativa", NotificationManager.IMPORTANCE_LOW)
            notifications().createNotificationChannel(channel)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION, notification(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION, notification(text))
        }
    }

    private fun notifications() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun notification(text: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, BotService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return builder
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Athena")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Parar", stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "athena"
        private const val NOTIFICATION = 1
        private const val ACTION_STOP = "com.killovsky.athena.STOP"

        fun start(context: Context) {
            val intent = Intent(context, BotService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BotService::class.java))
        }
    }
}
