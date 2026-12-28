package com.killovsky.athena.core

/** JSON sobre os tipos do Kotlin: Map, List, String, Long, Double, Boolean e null. */
object Json {
    private const val MAX_DEPTH = 64

    fun parse(text: String): Any? = Parser(text).run {
        val value = value(0)
        skipSpaces()
        require(position == text.length) { "conteúdo após o fim do JSON" }
        value
    }

    fun parseObject(text: String): Map<String, Any?> =
        requireNotNull(parse(text).asObject()) { "esperado um objeto JSON" }

    fun write(value: Any?, pretty: Boolean = false): String = buildString { write(value, if (pretty) 0 else null) }

    private fun StringBuilder.write(value: Any?, indent: Int?) {
        when (value) {
            null -> append("null")
            is String -> quote(value)
            is Map<*, *> -> container('{', '}', value.entries, indent) { entry, next ->
                quote(entry.key.toString())
                append(if (next == null) ":" else ": ")
                write(entry.value, next)
            }
            is Iterable<*> -> container('[', ']', value.toList(), indent) { item, next -> write(item, next) }
            else -> append(value.toString())
        }
    }

    private fun <T> StringBuilder.container(
        open: Char,
        close: Char,
        items: Collection<T>,
        indent: Int?,
        item: StringBuilder.(T, Int?) -> Unit,
    ) {
        append(open)
        val next = indent?.plus(1)
        items.forEachIndexed { index, element ->
            if (index > 0) append(',')
            if (next != null) append('\n').append("  ".repeat(next))
            item(element, next)
        }
        if (indent != null && items.isNotEmpty()) append('\n').append("  ".repeat(indent))
        append(close)
    }

    private fun StringBuilder.quote(text: String) {
        append('"')
        for (char in text) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    private class Parser(private val text: String) {
        var position = 0

        fun skipSpaces() {
            while (position < text.length && text[position].isWhitespace()) position++
        }

        fun value(depth: Int): Any? {
            require(depth <= MAX_DEPTH) { "JSON aninhado demais" }
            skipSpaces()
            require(position < text.length) { "JSON incompleto" }
            return when (text[position]) {
                '{' -> objectValue(depth)
                '[' -> arrayValue(depth)
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }

        private fun objectValue(depth: Int): Map<String, Any?> {
            val result = LinkedHashMap<String, Any?>()
            position++
            if (consume('}')) return result
            do {
                skipSpaces()
                val key = string()
                expect(':')
                result[key] = value(depth + 1)
            } while (consume(','))
            expect('}')
            return result
        }

        private fun arrayValue(depth: Int): List<Any?> {
            val result = ArrayList<Any?>()
            position++
            if (consume(']')) return result
            do result.add(value(depth + 1)) while (consume(','))
            expect(']')
            return result
        }

        private fun string(): String {
            require(position < text.length && text[position] == '"') { "texto esperado na posição $position" }
            position++
            val result = StringBuilder()
            while (true) {
                require(position < text.length) { "texto sem fim" }
                val char = text[position++]
                if (char == '"') return result.toString()
                if (char != '\\') {
                    result.append(char)
                    continue
                }
                require(position < text.length) { "escape incompleto" }
                when (val escape = text[position++]) {
                    'n' -> result.append('\n')
                    't' -> result.append('\t')
                    'r' -> result.append('\r')
                    'b' -> result.append('\b')
                    'f' -> result.append('\u000C')
                    'u' -> {
                        require(position + 4 <= text.length) { "escape incompleto" }
                        result.append(text.substring(position, position + 4).toInt(16).toChar())
                        position += 4
                    }
                    else -> result.append(escape)
                }
            }
        }

        private fun number(): Any {
            val start = position
            while (position < text.length && text[position] in "+-.eE0123456789") position++
            val literal = text.substring(start, position)
            return literal.toLongOrNull() ?: requireNotNull(literal.toDoubleOrNull()) {
                "valor inesperado na posição $start"
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            require(text.startsWith(word, position)) { "valor inesperado na posição $position" }
            position += word.length
            return result
        }

        private fun consume(expected: Char): Boolean {
            skipSpaces()
            if (position >= text.length || text[position] != expected) return false
            position++
            return true
        }

        private fun expect(expected: Char) =
            require(consume(expected)) { "esperado '$expected' na posição $position" }
    }
}

@Suppress("UNCHECKED_CAST")
fun Any?.asObject(): Map<String, Any?>? = this as? Map<String, Any?>

fun Any?.asList(): List<Any?> = this as? List<Any?> ?: emptyList()

fun Map<String, Any?>.text(key: String): String = this[key]?.toString().orEmpty()

fun Map<String, Any?>.flag(key: String): Boolean = this[key] == true

fun Map<String, Any?>.objects(key: String): List<Map<String, Any?>> = this[key].asList().mapNotNull { it.asObject() }
