package com.killovsky.athena.ui.screens

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import com.killovsky.athena.MainActivity
import com.killovsky.athena.data.Favorites
import com.killovsky.athena.data.Pinning
import com.killovsky.athena.data.Session
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.alert
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.row
import com.killovsky.athena.ui.toast

class WebScreen(host: MainActivity, private val start: String) : Screen(host) {
    override var title = "Carregando…"
        private set

    override val needsSession get() = false

    private var url = start
    private var web: WebView? = null
    private var chosenFiles: ValueCallback<Array<Uri>>? = null
    private var renewed = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun createView(): View = with(host) {
        Session.syncCookie()
        val view = WebView(this)
        web = view
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
        }
        view.webViewClient = pageClient()
        view.webChromeClient = pageChrome()
        view.setDownloadListener { link, _, _, _, _ -> openOutside(link) }
        view.loadUrl(url)

        val bar = row(
            button("‹", Tone.PLAIN) { if (view.canGoBack()) view.goBack() },
            button("›", Tone.PLAIN) { if (view.canGoForward()) view.goForward() },
            button("↻", Tone.PLAIN) { view.reload() },
            button(if (url in Favorites(this)) "★" else "☆", Tone.PLAIN) { toggleFavorite() },
            button("↗", Tone.PLAIN) { openOutside(url) },
        )
        column().apply {
            addView(view, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bar)
        }
    }

    override fun detach() {
        super.detach()
        chosenFiles?.onReceiveValue(null)
        chosenFiles = null
        web?.apply {
            (parent as? LinearLayout)?.removeView(this)
            destroy()
        }
        web = null
    }

    override fun onBack(): Boolean {
        val view = web ?: return false
        if (!view.canGoBack()) return false
        view.goBack()
        return true
    }

    override fun onActivityResult(code: Int, data: Intent?) {
        if (code != PICK_FILE) return
        chosenFiles?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(android.app.Activity.RESULT_OK, data))
        chosenFiles = null
    }

    private fun toggleFavorite() {
        val added = Favorites(host).toggle(url)
        host.toast(if (added) "Adicionado aos favoritos" else "Removido dos favoritos")
    }

    private fun openOutside(link: String) {
        try {
            host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (error: ActivityNotFoundException) {
            host.toast("Nenhum navegador disponível")
        }
    }

    private fun pageClient() = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val scheme = request.url.scheme.orEmpty()
            if (scheme == "http" || scheme == "https") return false
            openOutside(request.url.toString())
            return true
        }

        override fun onPageFinished(view: WebView, finished: String) {
            url = finished
            title = view.title?.takeIf { it.isNotBlank() } ?: Uri.parse(finished).path.orEmpty()
            host.updateHeader()
            renewSessionIfNeeded(view, finished)
        }

        @SuppressLint("WebViewClientOnReceivedSslError")
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            val pin = Session.profile?.fingerprint.orEmpty()
            if (pin.isNotEmpty() && Pinning.fingerprint(error.certificate) == pin) {
                handler.proceed()
            } else {
                handler.cancel()
                host.alert("Certificado recusado", "O certificado desta página não é confiável.")
            }
        }
    }

    /** A sessão da Iris dura uma hora; se a página cair no login, renova e volta uma vez. */
    private fun renewSessionIfNeeded(view: WebView, finished: String) {
        val current = Session.client ?: return
        if (renewed || finished != "${current.baseUrl}/login") return
        renewed = true
        val destination = if (start == finished) "${current.baseUrl}/terminal" else start
        load({ current.login(stale = current.sessionId) }) { view.loadUrl(destination) }
    }

    private fun pageChrome() = object : WebChromeClient() {
        override fun onShowFileChooser(
            view: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams,
        ): Boolean {
            chosenFiles?.onReceiveValue(null)
            chosenFiles = callback
            return try {
                host.startActivityForResult(params.createIntent(), PICK_FILE)
                true
            } catch (error: ActivityNotFoundException) {
                chosenFiles = null
                false
            }
        }
    }

    companion object {
        private const val PICK_FILE = 10

        fun page(host: MainActivity, path: String) = WebScreen(host, Session.client?.baseUrl.orEmpty() + path)
    }
}
