package autojs6.mobile.studio.core.codegen

import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.stringParam
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToLong

/**
 * Deterministic AutoJs6 6.8+ JavaScript generator for the restricted Block DSL.
 *
 * Every block renders to a list of unindented lines; nesting adds exactly one
 * [INDENT] per level. Output is stable for identical input (no timestamps), has
 * no trailing whitespace and no blank lines inside empty bodies.
 *
 * This only renders source text. It never evaluates, uploads or executes the
 * generated script.
 */
object CodeGen {

    private const val INDENT = "  "
    private val NON_IDENT_CHARS = Regex("[^A-Za-z0-9_$]")
    private val LINE_BREAKS = Regex("[\\r\\n\\u2028\\u2029]+")

    private val OCR_ENGINES = setOf("mlkit", "paddle", "rapid")
    private const val DEFAULT_OCR_ENGINE = "rapid"
    private const val DEFAULT_SELECTOR_TEXT = "签到"
    private const val DEFAULT_COLOR = "#C6F36A"

    // Safe-area margins (px) for the coordinate fallback click: avoid status bar / gesture bar.
    private const val SAFE_LEFT = 24
    private const val SAFE_TOP = 72
    private const val SAFE_BOTTOM = 48

    private const val DEFAULT_SLEEP_MS = 500.0
    private const val DEFAULT_KEEP_AWAKE_MS = 300_000.0
    private const val DEFAULT_FIND_TIMEOUT_MS = 3000.0
    private const val DEFAULT_FLOW_TIMEOUT_MS = 5000.0
    private const val MIN_FLOW_TIMEOUT_MS = 100.0
    private const val DEFAULT_GUARD_MAX = 10.0
    private const val GUARD_MAX_LOWER = 1.0
    private const val GUARD_MAX_UPPER = 100.0
    private const val DEFAULT_GUARD_INTERVAL_MS = 500.0
    private const val MIN_GUARD_INTERVAL_MS = 100.0

    fun generateCode(project: Project): String = buildString {
        appendLine("\"use strict\";")
        appendLine()
        appendLine("// Generated for AutoJs6 ${oneLine(project.targetVersion)} / ${oneLine(project.runtime)}")
        appendLine("// Project: ${oneLine(project.name)}")
        appendLine("// Verify optional plugin availability on the target device before running.")
        appendLine()
        appendLine("async function main() {")
        nested(project.root).forEach { appendLine(it) }
        appendLine("}")
        appendLine()
        project.modules.forEach { module ->
            val name = ident(module.name, "module")
            val params = module.params.orEmpty().joinToString(", ") { ident(it, "arg") }
            appendLine("function $name($params) {")
            nested(module.blocks).forEach { appendLine(it) }
            appendLine("}")
            appendLine()
        }
        appendLine("main().catch((error) => console.error(error));")
    }

    // ---- helpers ----

    private fun quote(value: Any?): String = JsonPrimitive(value?.toString() ?: "").toString()

    private fun oneLine(value: String): String = value.replace(LINE_BREAKS, " ").trim()

    private fun ident(value: Any?, fallback: String): String {
        val sanitized = value?.toString().orEmpty().ifEmpty { fallback }.replace(NON_IDENT_CHARS, "_")
        val first = sanitized.firstOrNull()
        val prefixed = if (first != null && (first.isLetter() || first == '_' || first == '$')) sanitized else "_$sanitized"
        return prefixed.ifEmpty { fallback }
    }

    private fun formatNumber(value: Double): String =
        if (value.isFinite() && value % 1.0 == 0.0) value.roundToLong().toString() else value.toString()

    /** Finite numeric parameter or [fallback]; NaN/Infinity never reach the script. */
    private fun Block.number(key: String, fallback: Double): Double =
        stringParam(key, "").trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: fallback

    private fun Block.num(key: String, fallback: Double): String = formatNumber(number(key, fallback))

    private fun Block.expr(key: String, fallback: String): String = stringParam(key, fallback).ifBlank { fallback }

    private fun indent(line: String): String = if (line.isEmpty()) line else INDENT + line

    private fun nested(blocks: List<Block>?): List<String> =
        blocks.orEmpty().flatMap { renderLines(it) }.map(::indent)

    /** Selector priority: id > desc > text > className(+depth/indexInParent) > default text. */
    private fun Block.selector(): String {
        val idValue = stringParam("id")
        val descValue = stringParam("desc")
        val textValue = stringParam("text")
        val classValue = stringParam("className")
        return when {
            idValue.isNotBlank() -> "id(${quote(idValue)})"
            descValue.isNotBlank() -> "desc(${quote(descValue)})"
            textValue.isNotBlank() -> "text(${quote(textValue)})"
            classValue.isNotBlank() -> buildString {
                append("className(${quote(classValue)})")
                stringParam("depth").trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                    ?.let { append(".depth(${formatNumber(Math.floor(it))})") }
                stringParam("indexInParent").trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                    ?.let { append(".indexInParent(${formatNumber(Math.floor(it))})") }
            }
            else -> "text(${quote(DEFAULT_SELECTOR_TEXT)})"
        }
    }

    private fun Block.findTimeout(): String =
        formatNumber(number("timeout", DEFAULT_FIND_TIMEOUT_MS).coerceAtLeast(0.0))

    private fun renderLines(block: Block): List<String> {
        val id = ident(block.id, "block")
        return when (block.type) {
            BlockType.WAIT_FOR_ACCESSIBILITY -> listOf("auto.waitFor();")

            BlockType.SLEEP -> listOf("sleep(${formatNumber(block.number("ms", DEFAULT_SLEEP_MS).coerceAtLeast(0.0))});")

            BlockType.KEEP_AWAKE ->
                listOf("device.keepAwake(${formatNumber(block.number("ms", DEFAULT_KEEP_AWAKE_MS).coerceAtLeast(1.0))});")

            BlockType.BACK -> listOf("back();")

            BlockType.HOME -> listOf("home();")

            BlockType.INTENT ->
                listOf("app.startActivity({ action: \"VIEW\", data: ${quote(block.stringParam("url"))} });")

            BlockType.CLICK_SELECTOR -> {
                val selector = block.selector()
                val timeout = block.findTimeout()
                listOf(
                    "const node_$id = $selector.findOne($timeout);",
                    "if (node_$id) {",
                    "  if (node_$id.clickable()) {",
                    "    node_$id.click();",
                    "  } else {",
                    "    const rect_$id = node_$id.bounds();",
                    "    const cx_$id = rect_$id.centerX();",
                    "    const cy_$id = rect_$id.centerY();",
                    "    if (cx_$id > $SAFE_LEFT && cy_$id > $SAFE_TOP && cy_$id < device.height - $SAFE_BOTTOM) click(cx_$id, cy_$id);",
                    "  }",
                    "}",
                )
            }

            BlockType.SWIPE -> listOf(
                "swipe(${block.num("x1", 500.0)}, ${block.num("y1", 1500.0)}, ${block.num("x2", 500.0)}, ${block.num("y2", 600.0)}, ${block.num("duration", 450.0)});",
            )

            BlockType.OCR -> {
                val engine = block.stringParam("engine", DEFAULT_OCR_ENGINE).takeIf { it in OCR_ENGINES } ?: DEFAULT_OCR_ENGINE
                listOf(
                    "const image_$id = images.captureScreen();",
                    "try {",
                    "  const text_$id = ocr.$engine.recognizeText(image_$id);",
                    "  console.log(text_$id);",
                    "} finally {",
                    "  image_$id.recycle();",
                    "}",
                )
            }

            BlockType.FIND_COLOR -> listOf(
                "const image_$id = images.captureScreen();",
                "try {",
                "  const point_$id = images.findColor(image_$id, ${quote(block.expr("color", DEFAULT_COLOR))}, { region: [${block.num("x", 0.0)}, ${block.num("y", 0.0)}, ${block.num("width", 500.0)}, ${block.num("height", 500.0)}] });",
                "  if (point_$id) console.log(point_$id);",
                "} finally {",
                "  image_$id.recycle();",
                "}",
            )

            BlockType.FIND_MULTI_COLORS -> listOf(
                "const image_$id = images.captureScreen();",
                "try {",
                "  const point_$id = images.findMultiColors(image_$id, ${quote(block.expr("color", DEFAULT_COLOR))}, [[${block.num("dx", 8.0)}, ${block.num("dy", 8.0)}, ${quote(block.expr("extraColor", "#FFFFFF"))}]], { region: [0, 0, device.width, device.height] });",
                "  if (point_$id) console.log(point_$id);",
                "} finally {",
                "  image_$id.recycle();",
                "}",
            )

            BlockType.BARCODE_DETECT_ALL -> listOf(
                "const codes_$id = barcode.detectAll();",
                "codes_$id.forEach((code) => console.log(code.getRawValue()));",
            )

            BlockType.YOLO_DETECT -> listOf(
                "// YOLO 需要已启用的 Provider、模型目录与匹配的 AutoJs6 版本。",
                "const detector_$id = yolo.load(${quote(block.expr("modelDir", "./models/yolo11n"))}, { component: ${quote(block.expr("component", "package/.ProviderService"))}, device: \"cpu\" });",
                "try {",
                "  const image_$id = images.captureScreen();",
                "  try {",
                "    const detections_$id = detector_$id.detect(image_$id);",
                "    console.log(detections_$id);",
                "  } finally {",
                "    image_$id.recycle();",
                "  }",
                "} finally {",
                "  detector_$id.close();",
                "}",
            )

            BlockType.IF -> buildList {
                add("if (${block.expr("condition", "true")}) {")
                addAll(nested(block.body))
                if (!block.elseBlocks.isNullOrEmpty()) {
                    add("} else {")
                    addAll(nested(block.elseBlocks))
                }
                add("}")
            }

            BlockType.FOR_OF -> buildList {
                val item = ident(block.stringParam("item", "item"), "item")
                add("for (const $item of ${block.expr("list", "[]")}) {")
                addAll(nested(block.body))
                add("}")
            }

            BlockType.WHILE_GUARD -> buildList {
                val max = block.number("max", DEFAULT_GUARD_MAX).coerceIn(GUARD_MAX_LOWER, GUARD_MAX_UPPER)
                val interval = block.number("interval", DEFAULT_GUARD_INTERVAL_MS).coerceAtLeast(MIN_GUARD_INTERVAL_MS)
                add("for (let guard_$id = 0; guard_$id < ${formatNumber(max)} && (${block.expr("condition", "false")}); guard_$id += 1) {")
                addAll(nested(block.body))
                add(indent("sleep(${formatNumber(interval)});"))
                add("}")
            }

            BlockType.TRY_CATCH -> buildList {
                val error = ident(block.stringParam("error", "error"), "error")
                add("try {")
                addAll(nested(block.body))
                add("} catch ($error) {")
                addAll(nested(block.catchBlocks))
                add("}")
            }

            BlockType.FLOW -> {
                val timeout = block.number("timeout", DEFAULT_FLOW_TIMEOUT_MS).coerceAtLeast(MIN_FLOW_TIMEOUT_MS)
                listOf(
                    "flow.wait(${quote(block.expr("selector", DEFAULT_SELECTOR_TEXT))}, ${formatNumber(timeout)}).click().catch((error) => console.warn(error.message));",
                )
            }

            BlockType.MAIL_SEND -> listOf(
                "// 需安装并配置 3-Stamp Mail 插件；请按已启用插件文档补全账户。",
                "mail.send(${quote(block.stringParam("to"))}, ${quote(block.expr("subject", "AutoJs6"))}, ${quote(block.expr("body", "运行完成"))});",
            )

            BlockType.LONG_CLICK_SELECTOR -> listOf(
                "const node_$id = ${block.selector()}.findOne(${block.findTimeout()});",
                "if (node_$id) node_$id.longClick();",
            )

            BlockType.SET_TEXT_SELECTOR -> listOf(
                "const node_$id = ${block.selector()}.findOne(${block.findTimeout()});",
                "if (node_$id) node_$id.setText(${quote(block.stringParam("input"))});",
            )

            BlockType.WAIT_FOR_SELECTOR -> {
                val selector = block.selector()
                listOf(
                    "if (!$selector.findOne(${block.findTimeout()})) {",
                    "  throw new Error(${quote("等待控件超时：$selector")});",
                    "}",
                )
            }

            BlockType.CLICK_POINT -> {
                val x = formatNumber(block.number("x", 0.0).coerceAtLeast(0.0))
                val y = formatNumber(block.number("y", 0.0).coerceAtLeast(0.0))
                val press = block.number("longPressMs", 0.0)
                listOf(if (press > 0) "press($x, $y, ${formatNumber(press)});" else "click($x, $y);")
            }

            BlockType.RAW_JS -> {
                val code = block.stringParam("code")
                if (code.isBlank()) emptyList() else code.lines().map { it.trimEnd() }
            }
        }
    }
}
