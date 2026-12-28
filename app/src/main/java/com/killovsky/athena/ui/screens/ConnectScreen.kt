package com.killovsky.athena.ui.screens

import android.text.InputType
import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.data.Pinning
import com.killovsky.athena.data.Profile
import com.killovsky.athena.data.ProfileStore
import com.killovsky.athena.data.SecretBox
import com.killovsky.athena.data.Session
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.card
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.confirm
import com.killovsky.athena.ui.field
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.row
import com.killovsky.athena.ui.scrolling
import com.killovsky.athena.ui.toast
import com.killovsky.athena.ui.toggle
import com.killovsky.athena.ui.value

class ConnectScreen(host: MainActivity, private var autoConnect: Boolean = false) : Screen(host) {
    override val title = "Conexões"
    override val needsSession = false

    private val store = ProfileStore(host)
    private var editing = store.active() ?: store.all().firstOrNull() ?: Profile()

    override fun createView(): View = with(host) {
        val page = column(padding = 16)
        store.all().forEach { profile ->
            val mark = if (profile.id == editing.id) "● " else ""
            page.add(card(mark + profile.name.ifEmpty { profile.url }, profile.url) {
                editing = profile
                refresh()
            })
        }

        val saved = editing.password()
        val name = field("Nome (ex.: Casa)", editing.name)
        val url = field("https://192.168.0.10:3443", editing.url, type = InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT)
        val username = field("Usuário (yourName)", editing.username)
        val password = field(
            "Senha (secretKey)",
            saved,
            type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        )
        val remember = toggle("Guardar a senha neste aparelho", editing.sealedPassword.isNotEmpty() || editing.url.isEmpty())

        fun read() = editing.copy(
            name = name.value.trim(),
            url = normalize(url.value),
            // A impressão aceita vale só para o endereço em que foi conferida.
            fingerprint = if (normalize(url.value) == editing.url) editing.fingerprint else "",
            username = username.value.trim(),
            sealedPassword = if (remember.isChecked && password.value.isNotEmpty()) SecretBox.seal(password.value) else "",
        )

        page.add(label("Endereço e acesso", bold = true))
        listOf(name, url, username, password, remember).forEach { page.add(it) }
        page.add(button("Conectar") { connect(read(), password.value) })
        page.add(row(
            button("Novo servidor", Tone.PLAIN) { editing = Profile(); refresh() },
            button("Excluir", Tone.DANGER) {
                confirm("Excluir conexão", "Remover ${editing.name.ifEmpty { editing.url }}?", "Excluir") {
                    store.delete(editing.id)
                    editing = store.all().firstOrNull() ?: Profile()
                    refresh()
                }
            },
        ))
        if (Session.client != null) {
            page.add(button("Desconectar", Tone.PLAIN) { Session.disconnect(); toast("Desconectado"); refresh() })
        }

        if (autoConnect && saved.isNotEmpty() && editing.url.isNotEmpty()) {
            autoConnect = false
            host.window.decorView.post { connect(editing, saved) }
        }
        scrolling(page)
    }

    /** Sem esquema, assume HTTPS. */
    private fun normalize(text: String): String {
        val trimmed = text.trim().trimEnd('/')
        return if (trimmed.isEmpty() || "://" in trimmed) trimmed else "https://$trimmed"
    }

    private fun connect(profile: Profile, password: String) {
        if (!profile.url.matches(Regex("^https?://[^/\\s]+$"))) {
            host.toast("Informe o endereço no formato https://host:porta")
            return
        }
        if (password.isEmpty()) {
            host.toast("Informe a senha")
            return
        }
        val secure = profile.url.startsWith("https://")
        load({ if (secure && profile.fingerprint.isEmpty()) Pinning.untrustedFingerprint(profile.url) else null }) { unknown ->
            if (unknown == null) {
                login(profile, password)
            } else {
                host.confirm(
                    "Certificado não reconhecido",
                    "Confira se a impressão SHA-256 é a do seu servidor antes de confiar:\n\n$unknown",
                    "Confiar neste",
                ) { login(profile.copy(fingerprint = unknown), password) }
            }
        }
    }

    private fun login(profile: Profile, password: String) {
        load({ Session.connect(host.applicationContext, profile, password) }, onError = { failed(profile, it) }) {
            store.save(profile)
            store.activeId = profile.id
            editing = profile
            host.open(HomeScreen(host))
        }
    }

    private fun failed(profile: Profile, error: Throwable) {
        val message = error.message ?: error.toString()
        val certificateChanged = profile.fingerprint.isNotEmpty() && error is javax.net.ssl.SSLException
        if (!certificateChanged) {
            host.confirm("Falha na conexão", message, "OK") {}
            return
        }
        host.confirm(
            "O certificado mudou",
            "A impressão não é a que você aceitou. Se não foi você que trocou o certificado, não continue.",
            "Esquecer a antiga",
        ) {
            editing = profile.copy(fingerprint = "")
            store.save(editing)
            refresh()
        }
    }
}
