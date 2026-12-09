package autojs6.mobile.studio.core.diagnose

import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.core.model.PluginState

/**
 * Bounded, syntax-oriented diagnostics for generated AutoJs6 JavaScript.
 *
 * This is intentionally NOT a Rhino parser, type checker or runtime verifier.
 * It only reports patterns it can prove from the text and stays silent when a
 * conclusion would require real scope/control-flow analysis. All rules run on
 * a masked copy of the source (see [JsTextMask]) so comments and string
 * literals never trigger findings.
 */
object Diagnose {

    const val MAX_DIAGNOSTICS = 80

    object Codes {
        const val CONST_REASSIGN = "CONST_REASSIGN"
        const val UNBOUNDED_LOOP = "UNBOUNDED_LOOP"
        const val PLUGIN_MISSING = "PLUGIN_MISSING"
        const val PLUGIN_UNKNOWN = "PLUGIN_UNKNOWN"
        const val IMAGE_NO_RECYCLE = "IMAGE_NO_RECYCLE"
        const val DYNAMIC_EVAL = "DYNAMIC_EVAL"
        const val DYNAMIC_FUNCTION = "DYNAMIC_FUNCTION"
        const val FIND_ONE_NO_TIMEOUT = "FIND_ONE_NO_TIMEOUT"
        const val EMPTY_CATCH = "EMPTY_CATCH"
    }

    private val constDeclaration = Regex("""\bconst\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val mutableDeclaration = Regex("""\b(?:let|var)\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val pluginUse = Regex("""(?<![\w$.])(ocr|opencv|barcode|yolo|flow|mail|docs)\s*\.""")
    private val unboundedLoop = Regex("""\b(?:while\s*\(\s*(?:true|1)\s*\)|for\s*\(\s*;\s*;\s*\))""")
    private val loopExit = Regex("""\b(?:break|return|throw)\b""")
    private val captureCall = Regex("""\bimages\.captureScreen\s*\(""")
    private val recycleCall = Regex("""\.recycle\s*\(""")
    private val evalCall = Regex("""(?<![\w$.])eval\s*\(""")
    private val newFunction = Regex("""\bnew\s+Function\s*\(""")
    private val findOneNoTimeout = Regex("""\.findOne\s*\(\s*\)""")
    private val emptyCatch = Regex("""\bcatch\s*(?:\([^)]*\))?\s*\{\s*\}""")

    fun diagnose(code: String, plugins: DevicePlugins): List<Diagnostic> {
        if (code.isBlank()) return emptyList()
        val masked = JsTextMask.mask(code)
        val diagnostics = mutableListOf<Diagnostic>()

        diagnostics += checkConstReassignment(masked.lines())
        diagnostics += checkUnboundedLoops(masked)
        diagnostics += checkPluginAvailability(masked, plugins)
        diagnostics += checkCaptureLifecycle(masked)
        diagnostics += checkDynamicCode(masked)
        diagnostics += checkFindOneTimeout(masked)
        diagnostics += checkEmptyCatch(masked)

        return diagnostics
            .distinctBy { "${it.code}:${it.line}:${it.message}" }
            .sortedWith(compareBy<Diagnostic> { it.line ?: Int.MAX_VALUE }.thenBy { it.severity })
            .take(MAX_DIAGNOSTICS)
    }

    private fun lineOf(text: String, offset: Int): Int {
        var line = 1
        for (i in 0 until offset.coerceAtMost(text.length)) if (text[i] == '\n') line++
        return line
    }

    private fun checkConstReassignment(lines: List<String>): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        val constLines = mutableMapOf<String, Int>()

        lines.forEachIndexed { index, line ->
            val lineNumber = index + 1
            val declaredHere = mutableSetOf<String>()
            constDeclaration.findAll(line).forEach {
                constLines[it.groupValues[1]] = lineNumber
                declaredHere += it.groupValues[1]
            }
            // A later let/var with the same name means a different scope; stop tracking to avoid false positives.
            mutableDeclaration.findAll(line).forEach {
                constLines.remove(it.groupValues[1])
                declaredHere += it.groupValues[1]
            }

            for ((name, declLine) in constLines) {
                if (declLine >= lineNumber || name in declaredHere) continue
                val escaped = Regex.escape(name)
                // Plain and compound assignment; excludes ==, === and arrow functions (=>).
                val write = Regex("""(?<![\w$.])$escaped\s*(?:\*\*|<<|>>>?|\?\?|&&|\|\||[-+*/%&|^])?=(?![=>])""")
                val update = Regex("""(?<![\w$.])$escaped\s*(?:\+\+|--)|(?:\+\+|--)\s*$escaped(?![\w$])""")
                if (write.containsMatchIn(line) || update.containsMatchIn(line)) {
                    result += Diagnostic(
                        severity = DiagnosticSeverity.ERROR,
                        code = Codes.CONST_REASSIGN,
                        message = "const 变量 $name（第 $declLine 行声明）在第 $lineNumber 行被重新赋值；AutoJs6 6.8+ / Rhino 会抛出 TypeError。",
                        line = lineNumber,
                        fix = "把第 $declLine 行的 const 改为 let，或为循环/重试创建新的局部变量。",
                    )
                }
            }
        }
        return result
    }

    private fun checkUnboundedLoops(masked: String): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        unboundedLoop.findAll(masked).forEach { match ->
            // `} while (true)` may be a do-while tail; stay silent rather than guess.
            if (followsClosingBrace(masked, match.range.first)) return@forEach
            val body = loopBody(masked, match.range.last + 1)
            // Any exit keyword in the body (even in a nested loop) silences the rule: conservative by design.
            if (loopExit.containsMatchIn(body)) return@forEach
            val line = lineOf(masked, match.range.first)
            result += Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = Codes.UNBOUNDED_LOOP,
                message = "第 $line 行的恒真循环体内没有 break/return/throw，脚本可能无法停止。",
                line = line,
                fix = "使用 whileGuard 积木限制次数，或在循环体内加入明确的 break 条件。",
            )
        }
        return result
    }

    private fun followsClosingBrace(text: String, start: Int): Boolean {
        if (!text.startsWith("while", start)) return false
        var i = start - 1
        while (i >= 0 && text[i].isWhitespace()) i--
        return i >= 0 && text[i] == '}'
    }

    private fun loopBody(text: String, from: Int): String {
        var i = from
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length) return ""
        if (text[i] != '{') {
            val end = text.indexOf(';', i).let { if (it < 0) text.length else it + 1 }
            return text.substring(i, end)
        }
        var depth = 0
        for (j in i until text.length) {
            when (text[j]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(i, j + 1)
                }
            }
        }
        return text.substring(i)
    }

    private fun checkPluginAvailability(masked: String, plugins: DevicePlugins): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        val seen = mutableSetOf<String>()
        pluginUse.findAll(masked).forEach { match ->
            val plugin = match.groupValues[1]
            if (!seen.add(plugin)) return@forEach
            val line = lineOf(masked, match.range.first)
            when (plugins.stateOf(plugin)) {
                PluginState.MISSING -> result += Diagnostic(
                    severity = DiagnosticSeverity.ERROR,
                    code = Codes.PLUGIN_MISSING,
                    message = "脚本引用了 $plugin API，但设备 Bridge 明确报告该插件未安装。",
                    line = line,
                    fix = "在 AutoJs6 中安装并启用 $plugin 插件，或改用不依赖插件的积木。",
                )

                PluginState.UNKNOWN -> result += Diagnostic(
                    severity = DiagnosticSeverity.WARN,
                    code = Codes.PLUGIN_UNKNOWN,
                    message = "脚本引用了 $plugin API，但尚未从设备读取到该插件状态。",
                    line = line,
                    fix = "连接 AutoJs6 MCP Bridge 并刷新插件清单后再验证。",
                )

                PluginState.AVAILABLE -> Unit
            }
        }
        return result
    }

    private fun checkCaptureLifecycle(masked: String): List<Diagnostic> {
        val captures = captureCall.findAll(masked).toList()
        if (captures.isEmpty()) return emptyList()
        val recycles = recycleCall.findAll(masked).count()
        if (recycles >= captures.size) return emptyList()
        return listOf(
            Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = Codes.IMAGE_NO_RECYCLE,
                message = "检测到 ${captures.size} 次截图，但只有 $recycles 次 recycle()；未回收的 Bitmap 可能耗尽内存。",
                line = lineOf(masked, captures.first().range.first),
                fix = "把截图放在 try/finally 中，并在 finally 调用 image.recycle()。",
            ),
        )
    }

    private fun checkDynamicCode(masked: String): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        evalCall.find(masked)?.let {
            result += Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = Codes.DYNAMIC_EVAL,
                message = "脚本包含 eval()，静态诊断无法确认其行为，且会绕过 AI 积木的安全表达式限制。",
                line = lineOf(masked, it.range.first),
                fix = "删除 eval()，改用受支持的积木。",
            )
        }
        newFunction.find(masked)?.let {
            result += Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = Codes.DYNAMIC_FUNCTION,
                message = "脚本使用 new Function() 动态构造代码，无法被静态校验。",
                line = lineOf(masked, it.range.first),
                fix = "删除动态函数构造，改用受支持的积木。",
            )
        }
        return result
    }

    private fun checkFindOneTimeout(masked: String): List<Diagnostic> =
        findOneNoTimeout.findAll(masked).map {
            val line = lineOf(masked, it.range.first)
            Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = Codes.FIND_ONE_NO_TIMEOUT,
                message = "第 $line 行的 findOne() 未设置超时，控件不存在时会无限阻塞。",
                line = line,
                fix = "传入超时毫秒数，例如 findOne(3000)，并处理返回 null 的情况。",
            )
        }.toList()

    private fun checkEmptyCatch(masked: String): List<Diagnostic> =
        emptyCatch.findAll(masked).map {
            val line = lineOf(masked, it.range.first)
            Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = Codes.EMPTY_CATCH,
                message = "第 $line 行的 catch 块为空，异常会被静默吞掉，难以排查失败原因。",
                line = line,
                fix = "在 catch 中至少调用 console.warn(error)，或移除 try/catch 让错误上抛。",
            )
        }.toList()
}
