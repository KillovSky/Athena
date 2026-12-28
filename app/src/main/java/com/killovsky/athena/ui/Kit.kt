package com.killovsky.athena.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.killovsky.athena.R

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.color(id: Int): Int = resources.getColor(id, theme)

fun Context.rounded(fill: Int, radius: Int = 4): GradientDrawable = GradientDrawable().apply {
    setColor(color(fill))
    cornerRadius = dp(radius).toFloat()
}

fun Context.column(vararg children: View, padding: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
    children.forEach { add(it) }
}

fun Context.row(vararg children: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    children.forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }) }
}

fun LinearLayout.add(child: View, spacing: Int = 8): View {
    addView(child, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dp(spacing) })
    return child
}

fun Context.scrolling(content: View): ScrollView = ScrollView(this).apply {
    isFillViewport = true
    addView(content)
}

fun Context.label(text: CharSequence, size: Float = 14f, muted: Boolean = false, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color(if (muted) R.color.muted else R.color.text))
        if (bold) typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

fun Context.heading(text: String): TextView = label(text, size = 17f, bold = true).apply { setPadding(0, dp(8), 0, 0) }

fun Context.card(title: String, subtitle: String = "", onClick: (() -> Unit)? = null): LinearLayout =
    column(label(title, size = 16f, bold = true), padding = 14).apply {
        if (subtitle.isNotEmpty()) add(label(subtitle, size = 13f, muted = true), spacing = 0)
        background = rounded(R.color.surface).apply { setStroke(dp(1), color(R.color.outline)) }
        if (onClick != null) {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

enum class Tone { PRIMARY, PLAIN, DANGER }

fun Context.button(text: String, tone: Tone = Tone.PRIMARY, onClick: () -> Unit): Button = Button(this).apply {
    this.text = text
    isAllCaps = false
    setTextColor(color(if (tone == Tone.PRIMARY) R.color.on_primary else R.color.text))
    background = rounded(
        when (tone) {
            Tone.PRIMARY -> R.color.primary
            Tone.PLAIN -> R.color.surface
            Tone.DANGER -> R.color.danger
        },
        radius = 4,
    )
    minHeight = dp(46)
    setOnClickListener { onClick() }
}

fun Context.field(
    hint: String,
    value: String = "",
    lines: Int = 1,
    type: Int = InputType.TYPE_CLASS_TEXT,
): EditText = EditText(this).apply {
    this.hint = hint
    setTextColor(color(R.color.text))
    setHintTextColor(color(R.color.muted))
    background = rounded(R.color.surface, radius = 4)
    setPadding(dp(12), dp(10), dp(12), dp(10))
    textSize = 15f
    if (lines > 1) {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minLines = lines
        gravity = Gravity.TOP
    } else {
        inputType = type
    }
    setText(value)
}

val EditText.value: String get() = text.toString()

fun Context.toggle(text: String, checked: Boolean, onChange: ((Boolean) -> Unit)? = null): Switch = Switch(this).apply {
    this.text = text
    setTextColor(color(R.color.text))
    isChecked = checked
    setPadding(0, dp(6), 0, dp(6))
    if (onChange != null) setOnCheckedChangeListener { _, state -> onChange(state) }
}

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

fun Context.alert(title: String, message: String) {
    AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
}

fun Context.confirm(title: String, message: String, action: String = "Confirmar", onConfirm: () -> Unit) {
    AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(message)
        .setPositiveButton(action) { _, _ -> onConfirm() }
        .setNegativeButton("Cancelar", null)
        .show()
}

fun Context.choose(title: String, options: List<String>, onChoose: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setItems(options.toTypedArray()) { _, which -> onChoose(which) }.show()
}

fun Context.copy(text: String) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Íris", text))
    toast("Copiado")
}

/** Faixa de meandro grego que separa o cabeçalho do conteúdo. */
class Meander(context: Context) : View(context) {
    private val unit = context.dp(3).toFloat()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = unit / 2
        color = context.color(R.color.primary)
    }
    private val path = Path()

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        path.reset()
        val top = paint.strokeWidth
        val bottom = height - paint.strokeWidth
        path.moveTo(0f, bottom)
        var x = 0f
        while (x < width) {
            path.lineTo(x, top)
            path.lineTo(x + 4 * unit, top)
            path.lineTo(x + 4 * unit, bottom - unit)
            path.lineTo(x + 2 * unit, bottom - unit)
            path.lineTo(x + 2 * unit, top + unit)
            path.moveTo(x, bottom)
            x += 6 * unit
            path.lineTo(x, bottom)
        }
    }

    override fun onDraw(canvas: Canvas) = canvas.drawPath(path, paint)
}
