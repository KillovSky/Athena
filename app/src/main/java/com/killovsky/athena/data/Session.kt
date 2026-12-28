package com.killovsky.athena.data

import android.content.Context
import android.webkit.CookieManager
import com.killovsky.athena.core.Catalog
import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.core.UrlTransport

/** Conexão ativa, compartilhada pelas telas enquanto o processo viver. */
object Session {
    var client: IrisClient? = null
        private set
    var profile: Profile? = null
        private set

    private var catalog: Catalog? = null

    fun catalog(context: Context): Catalog = catalog
        ?: Catalog(context.assets.open("endpoints.json").bufferedReader().use { it.readText() })
            .also { catalog = it }

    /** Faz login (bloqueia). O cookie permite que as páginas web abram já autenticadas. */
    fun connect(context: Context, target: Profile, password: String) {
        val transport = UrlTransport { Pinning.configure(it, target.fingerprint) }
        val fresh = IrisClient(target.url, target.username, password, catalog(context), transport)
        val session = fresh.login()
        CookieManager.getInstance().setCookie(target.url, "terminal_sid=$session; Path=/; SameSite=Strict")
        client = fresh
        profile = target
    }

    /** Repassa a sessão atual ao navegador (ela muda quando o cliente refaz o login). */
    fun syncCookie() {
        val current = client ?: return
        val session = current.sessionId ?: return
        CookieManager.getInstance().setCookie(current.baseUrl, "terminal_sid=$session; Path=/; SameSite=Strict")
    }

    fun disconnect() {
        val current = client
        client = null
        profile = null
        CookieManager.getInstance().removeAllCookies(null)
        Thread { current?.logout() }.start()
    }
}
