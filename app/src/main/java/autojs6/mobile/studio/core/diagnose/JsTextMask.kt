package autojs6.mobile.studio.core.diagnose

/**
 * Blanks out comments and string/template literal contents while preserving
 * length and line breaks, so regex rules never match text inside literals or
 * comments and reported offsets/line numbers stay valid.
 *
 * Not a full tokenizer: regex literals are not recognised.
 */
internal object JsTextMask {

    fun mask(code: String): String {
        val out = StringBuilder(code.length)
        val n = code.length
        var i = 0
        while (i < n) {
            val c = code[i]
            val next = if (i + 1 < n) code[i + 1] else '\u0000'
            when {
                c == '/' && next == '/' -> {
                    while (i < n && code[i] != '\n') {
                        out.append(' ')
                        i++
                    }
                }

                c == '/' && next == '*' -> {
                    out.append("  ")
                    i += 2
                    while (i < n && !(code[i] == '*' && i + 1 < n && code[i + 1] == '/')) {
                        out.append(blank(code[i]))
                        i++
                    }
                    if (i < n) {
                        out.append("  ")
                        i += 2
                    }
                }

                c == '"' || c == '\'' || c == '`' -> {
                    out.append(c)
                    i++
                    while (i < n && code[i] != c) {
                        if (code[i] == '\\' && i + 1 < n) {
                            out.append(' ')
                            out.append(blank(code[i + 1]))
                            i += 2
                            continue
                        }
                        if (code[i] == '\n' && c != '`') break // unterminated literal: stop at line end
                        out.append(blank(code[i]))
                        i++
                    }
                    if (i < n && code[i] == c) {
                        out.append(c)
                        i++
                    }
                }

                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun blank(c: Char): Char = if (c == '\n') '\n' else ' '
}
