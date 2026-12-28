package com.killovsky.athena.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.view.View
import com.killovsky.athena.MainActivity
import com.killovsky.athena.core.asList
import com.killovsky.athena.core.asObject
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
import com.killovsky.athena.ui.value

private const val PICK_ATTACHMENT = 20
private const val MAX_ATTACHMENT = 16 * 1024 * 1024

class MessagesScreen(host: MainActivity, private var chatId: String = "") : Screen(host) {
    override val title = "Mensagens"

    private var draft = ""
    private var history: List<Map<String, Any?>> = emptyList()
    private var replyTo: Map<String, Any?>? = null
    private var capture: () -> Unit = {}

    override fun createView(): View = with(host) {
        val chat = field("ID da conversa ou número com DDI", chatId)
        val text = field("Mensagem", draft, lines = 3)
        capture = {
            chatId = chat.value.trim()
            draft = text.value
        }

        val page = column(padding = 16)
        page.add(chat)
        page.add(row(
            button("Escolher conversa", Tone.PLAIN) { capture(); chooseChat() },
            button("Ver recentes", Tone.PLAIN) { capture(); loadHistory() },
        ))
        replyTo?.let { quoted ->
            page.add(card("Respondendo a ${quoted.text("senderName")}", quoted.text("body").take(120)) {
                capture(); replyTo = null; refresh()
            })
        }
        page.add(text)
        page.add(row(
            button("Enviar") { capture(); send() },
            button("Anexar arquivo", Tone.PLAIN) { capture(); pickFile() },
        ))

        if (history.isNotEmpty()) page.add(heading("Recentes (toque para agir)"))
        history.asReversed().forEach { message ->
            val author = message.text("senderName").ifEmpty { message.text("senderId") }
            val body = message.text("body").ifEmpty { "[${message.text("mediaType")}]" }
            page.add(card(author, body.take(300)) { capture(); act(message) })
        }
        scrolling(page)
    }

    override fun detach() {
        capture()
        super.detach()
    }

    /** Um número solto vira o ID de conversa privada. */
    private fun target(): String? {
        val digits = chatId.filter { it.isDigit() }
        return when {
            "@" in chatId -> chatId
            digits.length >= 8 -> "$digits@s.whatsapp.net"
            else -> null.also { host.toast("Informe a conversa") }
        }
    }

    private fun send() {
        val chat = target() ?: return
        if (draft.isBlank()) return host.toast("Escreva a mensagem")
        val params = mutableMapOf<String, Any?>("chatId" to chat, "text" to draft)
        replyTo?.let {
            params["quotedMsgKey"] = it["key"]
            params["quotedBody"] = it.text("body")
            params["senderParticipant"] = it.text("senderId")
        }
        load({ client.json("send", params) }) {
            draft = ""
            replyTo = null
            host.toast("Enviada")
            refresh()
        }
    }

    private fun chooseChat() {
        load({
            val groups = client.json("groups").objects("groups")
                .map { it.text("name").ifEmpty { it.text("id") } to it.text("id") }
            val recent = client.json("lastMessages")["lastMessages"]
            val messages = recent.asObject()?.values?.toList() ?: recent.asList()
            val chats = messages.mapNotNull { it.asObject() }
                .map { it.text("chatName").ifEmpty { it.text("chatId") } to it.text("chatId") }
            (groups + chats).filter { it.second.isNotEmpty() }.distinctBy { it.second }
        }) { chats ->
            if (chats.isEmpty()) return@load host.toast("Nenhuma conversa disponível")
            host.choose("Conversas", chats.map { it.first }) {
                chatId = chats[it].second
                history = emptyList()
                loadHistory()
            }
        }
    }

    private fun loadHistory() {
        val chat = target() ?: return refresh()
        load({ client.json("messages", mapOf("chatId" to chat, "limit" to 40)).objects("messages") }) {
            history = it
            if (it.isEmpty()) host.toast("Sem mensagens recentes")
            refresh()
        }
    }

    private fun act(message: Map<String, Any?>) {
        val id = message.text("id")
        val chat = message.text("chatId")
        val key = message["key"].asObject().orEmpty()
        val base = mapOf("chatId" to chat, "msgId" to id, "remoteJid" to key["remoteJid"])
        host.choose("Mensagem", listOf("Responder", "Reagir", "Fixar", "Apagar para todos", "Copiar texto", "Copiar ID")) {
            when (it) {
                0 -> { chatId = chat; replyTo = message; refresh() }
                1 -> react(base + ("senderId" to message["senderId"]))
                2 -> run("pin", base + ("fromMe" to message["fromMe"]), "Fixada")
                3 -> host.confirm("Apagar", "Apagar esta mensagem para todos?", "Apagar") {
                    run("delete", base + ("fromMe" to message["fromMe"]), "Apagada")
                }
                4 -> host.copy(message.text("body"))
                5 -> host.copy(id)
            }
        }
    }

    private fun react(base: Map<String, Any?>) {
        val emojis = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")
        host.choose("Reagir", emojis) { run("react", base + ("emoji" to emojis[it]), "Reação enviada") }
    }

    private fun run(action: String, params: Map<String, Any?>, success: String) {
        load({ client.json(action, params) }) { host.toast(success) }
    }

    private fun pickFile() {
        if (target() == null) return
        val intent = Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
        host.startActivityForResult(intent, PICK_ATTACHMENT)
    }

    override fun onActivityResult(code: Int, data: Intent?) {
        val uri = data?.data ?: return
        val chat = target() ?: return
        if (code != PICK_ATTACHMENT) return
        val name = fileName(uri)
        host.confirm("Enviar arquivo", "Enviar “$name” para $chat?", "Enviar") { upload(chat, uri, name) }
    }

    private fun upload(chat: String, uri: Uri, name: String) {
        val caption = draft
        load({
            val bytes = host.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Não foi possível ler o arquivo.")
            require(bytes.size <= MAX_ATTACHMENT) { "O arquivo passa de 16 MB." }
            client.json(
                "sendMedia",
                mapOf(
                    "chatId" to chat,
                    "mediaBase64" to Base64.encodeToString(bytes, Base64.NO_WRAP),
                    "mimetype" to (host.contentResolver.getType(uri) ?: "application/octet-stream"),
                    "filename" to name,
                    "caption" to caption.ifBlank { null },
                ),
            )
        }) { host.toast("Arquivo enviado") }
    }

    private fun fileName(uri: Uri): String {
        host.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) ?: "arquivo"
        }
        return "arquivo"
    }
}
