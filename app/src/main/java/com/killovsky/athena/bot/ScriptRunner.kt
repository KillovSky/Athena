package com.killovsky.athena.bot

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.asObject
import com.killovsky.athena.core.text
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Roda o JavaScript de um comando em uma WebView sem rede, sem arquivos e sem ponte para o app.
 * Os dados da mensagem entram como JSON e nunca viram código. Não chame na thread principal.
 */
class ScriptRunner(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    fun run(code: String, values: Map<String, Any?>): String {
        val done = CountDownLatch(1)
        var raw: String? = null
        var view: WebView? = null
        main.post {
            view = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.blockNetworkLoads = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                val source = "(function(){try{const r=(function(ctx){\n$code\n})(${Json.write(values)});" +
                    "return {ok:String(r==null?'':r)}}catch(e){return {error:String(e)}}})()"
                evaluateJavascript(source) {
                    raw = it
                    done.countDown()
                }
            }
        }
        val finished = done.await(3, TimeUnit.SECONDS)
        main.post { view?.destroy() }
        check(finished) { "O código passou de 3 segundos." }
        val result = checkNotNull(Json.parse(raw ?: "null").asObject()) { "Erro de sintaxe no código." }
        check("error" !in result) { result.text("error") }
        return result.text("ok").take(3500)
    }
}
