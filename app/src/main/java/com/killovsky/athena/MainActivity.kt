package com.killovsky.athena

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.killovsky.athena.data.Session
import com.killovsky.athena.ui.Meander
import com.killovsky.athena.ui.Screen
import com.killovsky.athena.ui.Tone
import com.killovsky.athena.ui.add
import com.killovsky.athena.ui.button
import com.killovsky.athena.ui.color
import com.killovsky.athena.ui.column
import com.killovsky.athena.ui.dp
import com.killovsky.athena.ui.label
import com.killovsky.athena.ui.screens.AthenaScreen
import com.killovsky.athena.ui.screens.ConnectScreen
import com.killovsky.athena.ui.screens.ConsoleScreen
import com.killovsky.athena.ui.screens.GroupsScreen
import com.killovsky.athena.ui.screens.HomeScreen
import com.killovsky.athena.ui.screens.MessagesScreen
import com.killovsky.athena.ui.screens.ServerScreen
import com.killovsky.athena.ui.screens.WebHubScreen
import com.killovsky.athena.ui.toast

/** Hospeda a pilha de telas, o cabeçalho e o menu lateral. */
class MainActivity : Activity() {
    private val stack = ArrayList<Screen>()
    private var pending = 0

    private lateinit var header: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var progress: ProgressBar
    private lateinit var scrim: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(createLayout())
        open(if (Session.client != null) HomeScreen(this) else ConnectScreen(this, autoConnect = true))
    }

    /** Troca toda a pilha, como faz uma escolha no menu. */
    fun open(screen: Screen) {
        stack.lastOrNull()?.detach()
        stack.clear()
        stack.add(screen)
        render()
    }

    fun push(screen: Screen) {
        stack.lastOrNull()?.detach()
        stack.add(screen)
        render()
    }

    fun pop() {
        if (stack.size < 2) return
        stack.removeAt(stack.lastIndex).detach()
        render()
    }

    fun render() {
        updateHeader()
        stack.last().attach(content)
    }

    fun updateHeader() = renderHeader(stack.last())

    fun busy(active: Boolean) {
        pending = (pending + if (active) 1 else -1).coerceAtLeast(0)
        progress.visibility = if (pending > 0) View.VISIBLE else View.INVISIBLE
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            scrim.visibility == View.VISIBLE -> scrim.visibility = View.GONE
            stack.last().onBack() -> Unit
            stack.size > 1 -> pop()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        stack.last().onActivityResult(requestCode, if (resultCode == RESULT_OK) data else null)
    }

    private fun createLayout(): View {
        header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(R.color.background))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            minimumHeight = dp(56)
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.INVISIBLE
        }
        content = FrameLayout(this)
        val page = column()
        page.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        page.addView(Meander(this), LinearLayout.LayoutParams(MATCH_PARENT, dp(12)))
        page.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, dp(4)))
        page.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        scrim = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(160, 0, 0, 0))
            visibility = View.GONE
            setOnClickListener { visibility = View.GONE }
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(color(R.color.background))
            addView(page)
            addView(scrim)
            setOnApplyWindowInsetsListener { view, insets -> applyInsets(view, insets) }
        }
        return root
    }

    private fun applyInsets(view: View, insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val area = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            view.setPadding(area.left, area.top, area.right, area.bottom)
        } else {
            @Suppress("DEPRECATION")
            view.setPadding(
                insets.systemWindowInsetLeft,
                insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom,
            )
        }
        return insets
    }

    private fun renderHeader(screen: Screen) {
        header.removeAllViews()
        fun action(text: String, onClick: () -> Unit) =
            header.addView(button(text, Tone.PLAIN, onClick), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        if (stack.size > 1) action("←", ::pop) else action("☰", ::openMenu)
        header.addView(
            label(screen.title, size = 18f, bold = true).apply { maxLines = 1 },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(8) },
        )
        screen.actions.forEach { (text, onClick) -> action(text, onClick) }
    }

    private fun openMenu() {
        val entries: List<Pair<String, (MainActivity) -> Screen>> = listOf(
            "Início" to ::HomeScreen,
            "Páginas da Íris" to ::WebHubScreen,
            "Athena" to ::AthenaScreen,
            "Mensagens" to { host -> MessagesScreen(host) },
            "Grupos" to ::GroupsScreen,
            "Console da API" to ::ConsoleScreen,
            "Servidor" to ::ServerScreen,
            "Conexões" to { host -> ConnectScreen(host) },
        )
        val menu = column(padding = 12)
        menu.add(label("Athena", size = 22f, bold = true), spacing = 16)
        entries.forEach { (title, create) ->
            menu.add(
                button(title, Tone.PLAIN) {
                    scrim.visibility = View.GONE
                    val screen = create(this)
                    if (screen.needsSession && Session.client == null) {
                        toast("Conecte-se a uma Íris primeiro")
                        open(ConnectScreen(this))
                    } else {
                        open(screen)
                    }
                }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0) },
            )
        }
        val panel = android.widget.ScrollView(this).apply {
            setBackgroundColor(color(R.color.background))
            isClickable = true
            addView(menu)
        }
        scrim.removeAllViews()
        scrim.addView(panel, FrameLayout.LayoutParams(dp(290), MATCH_PARENT))
        scrim.visibility = View.VISIBLE
    }
}
