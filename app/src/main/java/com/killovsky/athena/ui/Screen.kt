package com.killovsky.athena.ui

import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import com.killovsky.athena.MainActivity
import com.killovsky.athena.core.IrisClient
import com.killovsky.athena.data.Session
import java.util.concurrent.Executors

/** Uma tela da pilha de navegação. A view é recriada sempre que a tela volta ao topo. */
abstract class Screen(protected val host: MainActivity) {
    abstract val title: String

    /** Ações do cabeçalho, como pares de rótulo e ação. */
    open val actions: List<Pair<String, () -> Unit>> get() = emptyList()

    /** Telas que só funcionam com uma sessão aberta. */
    open val needsSession: Boolean get() = true

    private var generation = 0

    abstract fun createView(): View

    fun attach(container: FrameLayout) {
        generation++
        container.removeAllViews()
        container.addView(createView())
    }

    /** Invalida os resultados pendentes quando a tela sai do topo. */
    open fun detach() {
        generation++
    }

    open fun onBack(): Boolean = false

    open fun onActivityResult(code: Int, data: Intent?) = Unit

    protected val client: IrisClient get() = checkNotNull(Session.client) { "Sem conexão." }

    /** Executa [work] fora da thread principal e entrega o resultado se a tela ainda estiver visível. */
    protected fun <T> load(work: () -> T, onError: ((Throwable) -> Unit)? = null, done: (T) -> Unit) {
        val requested = generation
        host.busy(true)
        executor.execute {
            val result = runCatching(work)
            host.runOnUiThread {
                host.busy(false)
                if (requested != generation || host.isFinishing) return@runOnUiThread
                Session.syncCookie()
                result.onSuccess(done).onFailure {
                    onError?.invoke(it) ?: host.alert("Não foi possível concluir", it.message ?: it.toString())
                }
            }
        }
    }

    protected fun refresh() = host.render()

    private companion object {
        val executor = Executors.newFixedThreadPool(4)
    }
}
