package pl.kaszmirmeble.ar

/**
 * Minimalny parser/serializer JSON w czystym Kotlinie (bez Androida).
 * Dzięki temu import projektu i kopia zapasowa działają tak samo w aplikacji
 * i w testach jednostkowych na JVM (org.json z Androida jest w testach pustą atrapą).
 * Typy: Map<String, Any?>, List<Any?>, String, Double, Boolean, null.
 */
object JsonMini {

    class JsonException(message: String) : Exception(message)

    /** Limit zagnieżdżenia — uszkodzony/złośliwy plik nie wysadzi stosu parsera. */
    private const val MAX_DEPTH = 100

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skipWs()
        val value = p.readValue()
        p.skipWs()
        if (!p.atEnd()) throw JsonException("Nadmiarowe znaki po końcu JSON (pozycja ${p.pos})")
        return value
    }

    fun stringify(value: Any?, indent: Int = -1): String {
        val sb = StringBuilder()
        write(sb, value, indent, 0)
        return sb.toString()
    }

    private fun write(sb: StringBuilder, value: Any?, indent: Int, level: Int) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(value.toString())
            is Int, is Long -> sb.append(value.toString())
            is Double -> {
                if (!value.isFinite()) sb.append("null")
                else if (value == Math.floor(value) && Math.abs(value) < 1e15) sb.append(value.toLong().toString())
                else sb.append(value.toString())
            }
            is Float -> write(sb, value.toDouble(), indent, level)
            is String -> writeString(sb, value)
            is Map<*, *> -> {
                if (value.isEmpty()) { sb.append("{}"); return }
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) sb.append(',')
                    first = false
                    newline(sb, indent, level + 1)
                    writeString(sb, k.toString())
                    sb.append(if (indent >= 0) ": " else ":")
                    write(sb, v, indent, level + 1)
                }
                newline(sb, indent, level)
                sb.append('}')
            }
            is List<*> -> {
                if (value.isEmpty()) { sb.append("[]"); return }
                sb.append('[')
                var first = true
                for (v in value) {
                    if (!first) sb.append(',')
                    first = false
                    newline(sb, indent, level + 1)
                    write(sb, v, indent, level + 1)
                }
                newline(sb, indent, level)
                sb.append(']')
            }
            else -> writeString(sb, value.toString())
        }
    }

    private fun newline(sb: StringBuilder, indent: Int, level: Int) {
        if (indent < 0) return
        sb.append('\n')
        repeat(indent * level) { sb.append(' ') }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c.code < 0x20) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(private val text: String) {
        var pos = 0
        fun atEnd() = pos >= text.length
        fun skipWs() { while (pos < text.length && text[pos] in " \t\r\n") pos++ }

        private fun fail(msg: String): Nothing = throw JsonException("$msg (pozycja $pos)")

        fun readValue(depth: Int = 0): Any? {
            if (depth > MAX_DEPTH) fail("JSON zagnieżdżony zbyt głęboko")
            if (atEnd()) fail("Pusty JSON")
            return when (text[pos]) {
                '{' -> readObject(depth)
                '[' -> readArray(depth)
                '"' -> readString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> readNumber()
            }
        }

        private fun expect(lit: String) {
            if (!text.regionMatches(pos, lit, 0, lit.length)) fail("Oczekiwano $lit")
            pos += lit.length
        }

        private fun readObject(depth: Int): Map<String, Any?> {
            pos++ // {
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (!atEnd() && text[pos] == '}') { pos++; return out }
            while (true) {
                skipWs()
                if (atEnd() || text[pos] != '"') fail("Oczekiwano nazwy pola")
                val key = readString()
                skipWs()
                if (atEnd() || text[pos] != ':') fail("Oczekiwano ':' po polu $key")
                pos++
                skipWs()
                out[key] = readValue(depth + 1)
                skipWs()
                if (atEnd()) fail("Niedomknięty obiekt JSON")
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return out }
                    else -> fail("Oczekiwano ',' albo '}'")
                }
            }
        }

        private fun readArray(depth: Int): List<Any?> {
            pos++ // [
            val out = mutableListOf<Any?>()
            skipWs()
            if (!atEnd() && text[pos] == ']') { pos++; return out }
            while (true) {
                skipWs()
                out.add(readValue(depth + 1))
                skipWs()
                if (atEnd()) fail("Niedomknięta tablica JSON")
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return out }
                    else -> fail("Oczekiwano ',' albo ']'")
                }
            }
        }

        private fun readString(): String {
            pos++ // "
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) fail("Niedomknięty tekst JSON")
                val c = text[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (atEnd()) fail("Niedomknięta sekwencja ucieczki")
                        when (val e = text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) fail("Zły zapis \\uXXXX")
                                val hex = text.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: fail("Zły zapis \\uXXXX")
                                pos += 4
                                // Para zastępcza (emoji itp.) — dokładamy drugą połowę, jeśli jest.
                                if (code in 0xD800..0xDBFF && pos + 6 <= text.length &&
                                    text[pos] == '\\' && text[pos + 1] == 'u'
                                ) {
                                    val low = text.substring(pos + 2, pos + 6).toIntOrNull(16)
                                    if (low != null && low in 0xDC00..0xDFFF) {
                                        pos += 6
                                        sb.appendCodePoint(0x10000 + ((code - 0xD800) shl 10) + (low - 0xDC00))
                                    } else sb.append(code.toChar())
                                } else sb.append(code.toChar())
                            }
                            else -> fail("Nieznana sekwencja \\$e")
                        }
                    }
                    else -> if (c.code < 0x20) fail("Znak sterujący w tekście JSON") else sb.append(c)
                }
            }
        }

        private fun readNumber(): Double {
            val start = pos
            if (!atEnd() && text[pos] == '-') pos++
            // Część całkowita: samo 0 albo cyfra 1-9 i dalsze cyfry (bez zer wiodących).
            if (atEnd() || !text[pos].isDigit()) fail("Oczekiwano wartości JSON")
            if (text[pos] == '0') pos++ else while (!atEnd() && text[pos].isDigit()) pos++
            if (!atEnd() && text[pos] == '.') {
                pos++
                if (atEnd() || !text[pos].isDigit()) fail("Zła liczba JSON")
                while (!atEnd() && text[pos].isDigit()) pos++
            }
            if (!atEnd() && (text[pos] == 'e' || text[pos] == 'E')) {
                pos++
                if (!atEnd() && (text[pos] == '+' || text[pos] == '-')) pos++
                if (atEnd() || !text[pos].isDigit()) fail("Zła liczba JSON")
                while (!atEnd() && text[pos].isDigit()) pos++
            }
            val value = text.substring(start, pos).toDoubleOrNull() ?: fail("Zła liczba JSON")
            if (!value.isFinite()) fail("Liczba JSON poza zakresem")
            return value
        }
    }
}
