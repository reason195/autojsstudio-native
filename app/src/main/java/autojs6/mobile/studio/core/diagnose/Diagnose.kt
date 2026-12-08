package autojs6.mobile.studio.core.diagnose

import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.PluginState

/**
 * Bounded, syntax-oriented diagnostics for generated AutoJs6 JavaScript.
 *
 * This is intentionally NOT a Rhino parser, type checker or runtime verifier.
 * It only reports patterns it can prove from the text and stays silent when a
 * conclusion would require real scope/control-flow analysis.
 */
object Diagnose {

    private data class ConstSymbol(val name: String, val line: Int)

    private val constDeclaration =
        Regex("""\bconst\s+([A-Za-z_$][A-Za-z0-9_$]*)""")

    private val pluginUse =
        Regex("""\b(ocr|opencv|barcode|yolo|flow|mail|docs)\s*\.""")

    fun diagnose(code: String, plugins: DevicePlugins): List<Diagnostic> {
        if (code.isBlank()) return emptyList()
        val lines = code.lines()
        val diagnostics = mutableListOf<Diagnostic>()

        diagnostics += checkConstReassignment(lines)
        diagnostics += checkUnboundedLoops(lines)
        diagnostics += checkPluginAvailability(code, plugins)
        diagnostics += checkCaptureLifecycle(code)
        diagnostics += checkDynamicCode(code)

        return diagnostics
            .distinctBy { "${it.code}:${it.line}:${it.message}" }
            .sortedWith(compareBy<Diagnostic> { it.line ?: Int.MAX_VALUE }.thenBy { it.severity })
            .take(80)
    }

    private fun checkConstReassignment(lines: List<String>): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        val declarations = mutableMapOf<String, ConstSymbol>()
        val reported = mutableSetOf<String>()

        lines.forEachIndexed { index, line ->
            val lineNumber = index + 1
            constDeclaration.findAll(line).forEach { match ->
                val name = match.groupValues[1]
                declarations[name] = ConstSymbol(name, lineNumber)
            }

            for (symbol in declarations.values) {
                if (symbol.line >= lineNumber) continue
                if (line.contains("const ${symbol.name}")) continue
                // Ignore property writes (obj.name = ...) and comparisons (==, ===, =>).
                val write = Regex("""(?<![\w$.])${Regex.escape(symbol.name)}\s*=(?!=)""")
                val update = Regex("""(?<![\w$.])${Regex.escape(symbol.name)}\s*(\+\+|--)""")
                if ((write.containsMatchIn(line) || update.containsMatchIn(line)) &&
                    reported.add("${symbol.name}:$lineNumber")
                ) {
                    result += Diagnostic(
                        severity = DiagnosticSeverity.ERROR,
                        code = "CONST_REASSIGN",
                        message = "const 变量 ${symbol.name} 在第 $lineNumber 行被重新赋值；AutoJs6 6.8+ / Rhino 会抛出 TypeError。",
                        line = lineNumber,
                        fix = "改用 let，或为循环/重试创建新的局部变量。",
                    )
                }
            }
        }
        return result
    }

    private fun checkUnboundedLoops(lines: List<String>): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        val loopStart = Regex("""\b(while\s*\(\s*true\s*\)|for\s*\(\s*;\s*;\s*\))""")

        lines.forEachIndexed { index, line ->
            if (!loopStart.containsMatchIn(line)) return@forEachIndexed
            val window = lines.drop(index).take(31).joinToString("\n")
            if (!Regex("""\bbreak\b""").containsMatchIn(window)) {
                result += Diagnostic(
                    severity = DiagnosticSeverity.WARN,
                    code = "UNBOUNDED_LOOP",
                    message = "第 ${index + 1} 行出现无可见 break 的恒真循环，可能导致脚本无法停止。",
                    line = index + 1,
                    fix = "使用 whileGuard 积木，或在循环体内加入明确的 break 条件。",
                )
            }
        }
        return result
    }

    private fun checkPluginAvailability(code: String, plugins: DevicePlugins): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        val seen = mutableSetOf<String>()
        pluginUse.findAll(code).forEach { match ->
            val plugin = match.groupValues[1]
            if (!seen.add(plugin)) return@forEach
            when (plugins.stateOf(plugin)) {
                PluginState.MISSING -> result += Diagnostic(
                    severity = DiagnosticSeverity.ERROR,
                    code = "PLUGIN_MISSING",
                    message = "脚本引用了 $plugin API，但设备 Bridge 明确报告该插件未安装。",
                    fix = "在 AutoJs6 中安装并启用 $plugin 插件，或改用不依赖插件的积木。",
                )

                PluginState.UNKNOWN -> result += Diagnostic(
                    severity = DiagnosticSeverity.WARN,
                    code = "PLUGIN_UNKNOWN",
                    message = "脚本引用了 $plugin API，但尚未从设备读取到该插件状态。",
                    fix = "连接 AutoJs6 MCP Bridge 并刷新插件清单后再验证。",
                )

                PluginState.AVAILABLE -> Unit
            }
        }
        return result
    }

    private fun checkCaptureLifecycle(code: String): List<Diagnostic> {
        val captures = Regex("""images\.captureScreen\s*\(""").findAll(code).count()
        if (captures == 0) return emptyList()
        val recycles = Regex("""\.recycle\s*\(""").findAll(code).count()
        if (recycles >= captures) return emptyList()
        return listOf(
            Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = "IMAGE_NO_RECYCLE",
                message = "检测到 $captures 次截图，但只有 $recycles 次 recycle()；未回收的 Bitmap 可能耗尽内存。",
                fix = "把截图放在 try/finally 中，并在 finally 调用 image.recycle()。",
            ),
        )
    }

    private fun checkDynamicCode(code: String): List<Diagnostic> {
        val result = mutableListOf<Diagnostic>()
        val eval = Regex("""\beval\s*\(""").find(code)
        if (eval != null) {
            result += Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = "DYNAMIC_EVAL",
                message = "脚本包含 eval()，静态诊断无法确认其行为，且会绕过 AI 积木的安全表达式限制。",
                line = code.take(eval.range.first).count { it == '\n' } + 1,
                fix = "删除 eval()，改用受支持的积木。",
            )
        }
        val function = Regex("""\bnew\s+Function\s*\(""").find(code)
        if (function != null) {
            result += Diagnostic(
                severity = DiagnosticSeverity.WARN,
                code = "DYNAMIC_FUNCTION",
                message = "脚本使用 new Function() 动态构造代码，无法被静态校验。",
                line = code.take(function.range.first).count { it == '\n' } + 1,
                fix = "删除动态函数构造，改用受支持的积木。",
            )
        }
        return result
    }
}
