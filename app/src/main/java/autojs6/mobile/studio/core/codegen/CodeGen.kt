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
 * This only renders source text. It never evaluates, uploads or executes the
 * generated script.
 */
object CodeGen {

    private fun quote(value: Any?): String = JsonPrimitive(value?.toString() ?: "").toString()

    private fun ident(value: Any?, fallback: String): String {
        val sanitized = (value?.toString().orEmpty().ifEmpty { fallback })
            .replace(Regex("[^A-Za-z0-9_$]"), "_")
        val prefixed = if (sanitized.firstOrNull()?.let { it.isLetter() || it == '_' || it == '$' } == true) {
            sanitized
        } else {
            "_$sanitized"
        }
        return prefixed.ifEmpty { fallback }
    }

    private fun Block.expr(key: String, fallback: String): String = stringParam(key, fallback)

    private fun formatNumber(value: Double): String =
        if (value.isFinite() && value % 1.0 == 0.0) value.roundToLong().toString() else value.toString()

    private fun Block.num(key: String, fallback: Double): String {
        val parsed = stringParam(key, "").toDoubleOrNull()
        return formatNumber(parsed ?: fallback)
    }

    private fun render(block: Block, depth: Int = 1): String {
        val pad = "  ".repeat(depth)
        val id = ident(block.id, "block")
        val body = { blocks: List<Block>? -> blocks.orEmpty().joinToString("\n") { render(it, depth + 1) } }

        return when (block.type) {
            BlockType.WAIT_FOR_ACCESSIBILITY -> "${pad}auto.waitFor();"

            BlockType.SLEEP -> "${pad}sleep(${block.num("ms", 500.0).coerceAtLeastNumber(0.0)});"

            BlockType.KEEP_AWAKE -> "${pad}device.keepAwake(${block.num("ms", 300000.0).coerceAtLeastNumber(1.0)});"

            BlockType.BACK -> "${pad}back();"

            BlockType.HOME -> "${pad}home();"

            BlockType.INTENT ->
                "${pad}app.startActivity({ action: \"VIEW\", data: ${quote(block.stringParam("url"))} });"

            BlockType.CLICK_SELECTOR -> {
                val selector = when {
                    block.stringParam("id").isNotBlank() -> "id(${quote(block.stringParam("id"))})"
                    block.stringParam("desc").isNotBlank() -> "desc(${quote(block.stringParam("desc"))})"
                    else -> "text(${quote(block.stringParam("text", "签到"))})"
                }
                val timeout = block.num("timeout", 3000.0).coerceAtLeastNumber(0.0)
                """
                |${pad}const node_$id = $selector.findOne($timeout);
                |${pad}if (node_$id) {
                |${pad}  if (node_$id.clickable()) {
                |${pad}    node_$id.click();
                |${pad}  } else {
                |${pad}    const rect_$id = node_$id.bounds();
                |${pad}    const cx_$id = rect_$id.centerX();
                |${pad}    const cy_$id = rect_$id.centerY();
                |${pad}    if (cx_$id > 24 && cy_$id > 72 && cy_$id < device.height - 48) click(cx_$id, cy_$id);
                |${pad}  }
                |${pad}}
                """.trimMargin()
            }

            BlockType.SWIPE ->
                "${pad}swipe(${block.num("x1", 500.0)}, ${block.num("y1", 1500.0)}, ${block.num("x2", 500.0)}, ${block.num("y2", 600.0)}, ${block.num("duration", 450.0)});"

            BlockType.OCR -> {
                val engine = block.expr("engine", "rapid")
                    .takeIf { it == "mlkit" || it == "paddle" || it == "rapid" } ?: "rapid"
                """
                |${pad}const image_$id = images.captureScreen();
                |${pad}try {
                |${pad}  const text_$id = ocr.$engine.recognizeText(image_$id);
                |${pad}  console.log(text_$id);
                |${pad}} finally {
                |${pad}  image_$id.recycle();
                |${pad}}
                """.trimMargin()
            }

            BlockType.FIND_COLOR ->
                """
                |${pad}const image_$id = images.captureScreen();
                |${pad}try {
                |${pad}  const point_$id = images.findColor(image_$id, ${quote(block.stringParam("color", "#C6F36A"))}, { region: [${block.num("x", 0.0)}, ${block.num("y", 0.0)}, ${block.num("width", 500.0)}, ${block.num("height", 500.0)}] });
                |${pad}  if (point_$id) console.log(point_$id);
                |${pad}} finally { image_$id.recycle(); }
                """.trimMargin()

            BlockType.FIND_MULTI_COLORS ->
                """
                |${pad}const image_$id = images.captureScreen();
                |${pad}try {
                |${pad}  const point_$id = images.findMultiColors(image_$id, ${quote(block.stringParam("color", "#C6F36A"))}, [[${block.num("dx", 8.0)}, ${block.num("dy", 8.0)}, ${quote(block.stringParam("extraColor", "#FFFFFF"))}]], { region: [0, 0, device.width, device.height] });
                |${pad}  if (point_$id) console.log(point_$id);
                |${pad}} finally { image_$id.recycle(); }
                """.trimMargin()

            BlockType.BARCODE_DETECT_ALL ->
                """
                |${pad}const codes_$id = barcode.detectAll();
                |${pad}codes_$id.forEach((code) => console.log(code.getRawValue()));
                """.trimMargin()

            BlockType.YOLO_DETECT ->
                """
                |${pad}// YOLO 需要已启用的 Provider、模型目录与匹配的 AutoJs6 版本。
                |${pad}const detector_$id = yolo.load(${quote(block.stringParam("modelDir", "./models/yolo11n"))}, { component: ${quote(block.stringParam("component", "package/.ProviderService"))}, device: "cpu" });
                |${pad}try {
                |${pad}  const image_$id = images.captureScreen();
                |${pad}  try { const detections_$id = detector_$id.detect(image_$id); console.log(detections_$id); } finally { image_$id.recycle(); }
                |${pad}} finally { detector_$id.close(); }
                """.trimMargin()

            BlockType.IF -> {
                val elsePart = if (!block.elseBlocks.isNullOrEmpty()) {
                    " else {\n${body(block.elseBlocks)}\n$pad}"
                } else {
                    ""
                }
                "${pad}if (${block.expr("condition", "true")}) {\n${body(block.body)}\n$pad}$elsePart"
            }

            BlockType.FOR_OF -> {
                val item = ident(block.stringParam("item", "item"), "item")
                "${pad}for (const $item of ${block.expr("list", "[]")}) {\n${body(block.body)}\n$pad}"
            }

            BlockType.WHILE_GUARD -> {
                val max = block.num("max", 10.0).toDoubleOrNull()?.coerceIn(1.0, 100.0) ?: 10.0
                val interval = block.num("interval", 500.0)
                """
                |${pad}for (let guard_$id = 0; guard_$id < ${formatNumber(max)} && (${block.expr("condition", "false")}); guard_$id += 1) {
                |${body(block.body)}
                |${pad}  sleep(${interval.toDoubleOrNull()?.coerceAtLeast(100.0)?.let(::formatNumber) ?: "500"});
                |${pad}}
                """.trimMargin()
            }

            BlockType.TRY_CATCH -> {
                val error = ident(block.stringParam("error", "error"), "error")
                "${pad}try {\n${body(block.body)}\n$pad} catch ($error) {\n${body(block.catchBlocks)}\n$pad}"
            }

            BlockType.FLOW -> {
                val timeout = block.num("timeout", 5000.0)
                "${pad}flow.wait(${quote(block.stringParam("selector", "签到"))}, ${timeout.toDoubleOrNull()?.coerceAtLeast(100.0)?.let(::formatNumber) ?: "5000"}).click().catch((error) => console.warn(error.message));"
            }

            BlockType.MAIL_SEND ->
                """
                |${pad}// 需安装并配置 3-Stamp Mail 插件；请按已启用插件文档补全账户。
                |${pad}mail.send(${quote(block.stringParam("to"))}, ${quote(block.stringParam("subject", "AutoJs6"))}, ${quote(block.stringParam("body", "运行完成"))});
                """.trimMargin()

            BlockType.RAW_JS -> block.stringParam("code")
                .split("\n")
                .joinToString("\n") { "$pad$it" }
        }
    }

    private fun String.coerceAtLeastNumber(minimum: Double): String {
        val value = toDoubleOrNull() ?: return this
        return formatNumber(value.coerceAtLeast(minimum))
    }

    fun generateCode(project: Project): String {
        val root = project.root.joinToString("\n\n") { render(it) }
        val modules = project.modules.joinToString("\n\n") { module ->
            val name = ident(module.name, "module")
            val params = module.params.orEmpty().joinToString(", ") { ident(it, "arg") }
            "function $name($params) {\n${module.blocks.joinToString("\n") { render(it) }}\n}"
        }

        return buildString {
            append("\"use strict\";\n\n")
            append("// Generated for AutoJs6 ${project.targetVersion} / ${project.runtime}\n")
            append("// Verify optional plugin availability on the target device before running.\n\n")
            append("async function main() {\n")
            append(root)
            append("\n}\n\n")
            if (modules.isNotEmpty()) {
                append(modules)
                append("\n\n")
            }
            append("main().catch((error) => console.error(error));\n")
        }
    }
}
