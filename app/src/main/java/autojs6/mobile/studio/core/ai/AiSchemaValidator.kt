package autojs6.mobile.studio.core.ai

import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.ProjectModule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Strict validator for model-produced Block DSL JSON. Rejects raw JavaScript,
 * unknown types/fields, unsafe expressions, duplicate ids and oversized trees.
 */
object AiSchemaValidator {

    private val json = Json { ignoreUnknownKeys = false; isLenient = false }

    private val identifierRegex = Regex("^[A-Za-z_$][A-Za-z0-9_$]{0,39}$")
    private val blockIdRegex = Regex("^[A-Za-z_$][A-Za-z0-9_$-]{0,39}$")
    private val projectIdRegex = Regex("^[A-Za-z0-9_-]{1,60}$")
    private val safeExpressionCharacters = Regex("^[A-Za-z0-9_$\\s.'\"!<>=&|()+*%\\[\\]\\-/]+$")
    private val unsafeExpressionTokens = Regex(
        "\\b(?:new|this|globalThis|window|document|process|require|eval|Function|constructor|prototype|__proto__|import|fetch|XMLHttpRequest|Java|Packages)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val functionCall = Regex("\\b[A-Za-z_$][A-Za-z0-9_$]*\\s*\\(")

    private val SELECTOR_PARAMS = setOf("id", "desc", "text", "className", "depth", "indexInParent", "timeout")

    private val aiBlockTypes = BlockType.entries.filter { it != BlockType.RAW_JS }
        .associateBy { it.wireName }

    private val allowedParams: Map<String, Set<String>> = mapOf(
        "waitForAccessibility" to emptySet(),
        "sleep" to setOf("ms"),
        "keepAwake" to setOf("ms"),
        "back" to emptySet(),
        "home" to emptySet(),
        "intent" to setOf("url"),
        "clickSelector" to SELECTOR_PARAMS,
        "longClickSelector" to SELECTOR_PARAMS,
        "setTextSelector" to SELECTOR_PARAMS + "input",
        "waitForSelector" to SELECTOR_PARAMS,
        "clickPoint" to setOf("x", "y", "longPressMs"),
        "swipe" to setOf("x1", "y1", "x2", "y2", "duration"),
        "ocr" to setOf("engine"),
        "findColor" to setOf("color", "x", "y", "width", "height"),
        "findMultiColors" to setOf("color", "dx", "dy", "extraColor"),
        "barcodeDetectAll" to emptySet(),
        "yoloDetect" to setOf("modelDir", "component"),
        "if" to setOf("condition"),
        "forOf" to setOf("item", "list"),
        "whileGuard" to setOf("condition", "max", "interval"),
        "tryCatch" to setOf("error"),
        "flow" to setOf("selector", "timeout"),
        "mailSend" to setOf("to", "subject", "body"),
    )

    data class Rewrite(val project: Project, val summary: String)

    fun parseRewrite(text: String): Rewrite {
        val candidate = extractJsonCandidate(text)
        val raw = try {
            json.parseToJsonElement(candidate)
        } catch (error: Exception) {
            throw AiValidationException("AI 返回内容不是有效 JSON。")
        }
        val root = raw as? JsonObject
            ?: throw AiValidationException("AI 返回内容必须是 JSON 对象。")
        requireOnlyKeys(root, setOf("project", "summary"), "顶层对象")
        val projectElement = root["project"]
            ?: throw AiValidationException("AI 输出缺少 project。")
        val projectObject = projectElement as? JsonObject
            ?: throw AiValidationException("project 必须是 JSON 对象。")
        val summary = root.stringValue("summary")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it.length <= 240 }
            ?: throw AiValidationException("summary 必须是 1–240 字符的文本。")
        return Rewrite(validateProject(projectObject), summary)
    }

    fun validateProject(project: JsonObject): Project {
        requireOnlyKeys(
            project,
            setOf("id", "name", "targetVersion", "runtime", "root", "modules"),
            "project",
        )
        val id = project.stringValue("id")
            ?.takeIf { projectIdRegex.matches(it) }
            ?: throw AiValidationException("project.id 格式无效。")
        val name = project.stringValue("name")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it.length <= 80 }
            ?: throw AiValidationException("project.name 必须是 1–80 字符的文本。")
        val targetVersion = project.stringValue("targetVersion")
            ?: throw AiValidationException("project.targetVersion 缺失。")
        if (targetVersion != autojs6.mobile.studio.core.model.TARGET_AUTOJS_VERSION) {
            throw AiValidationException("目标 AutoJs6 版本必须是 ${autojs6.mobile.studio.core.model.TARGET_AUTOJS_VERSION}。")
        }
        val runtime = project.stringValue("runtime")
            ?: throw AiValidationException("project.runtime 缺失。")
        if (runtime != autojs6.mobile.studio.core.model.TARGET_RUNTIME) {
            throw AiValidationException("运行时必须是 ${autojs6.mobile.studio.core.model.TARGET_RUNTIME}。")
        }

        val rootArray = project["root"] as? JsonArray
            ?: throw AiValidationException("project.root 必须是数组。")
        if (rootArray.size !in 1..80) {
            throw AiValidationException("project.root 必须包含 1–80 个积木。")
        }
        val modulesArray = project["modules"] as? JsonArray
            ?: throw AiValidationException("project.modules 必须是数组。")
        if (modulesArray.size > 20) {
            throw AiValidationException("project.modules 最多 20 个模块。")
        }

        val context = Context()
        val root = rootArray.map { validateBlock(it, context, depth = 1) }
        val modules = modulesArray.map { element ->
            val module = element as? JsonObject
                ?: throw AiValidationException("模块必须是 JSON 对象。")
            requireOnlyKeys(module, setOf("name", "params", "blocks"), "module")
            val moduleName = module.stringValue("name")
                ?.takeIf { identifierRegex.matches(it) }
                ?: throw AiValidationException("模块名必须是合法的 JavaScript 标识符。")
            val params = module["params"]?.takeIf { it !is JsonNull }?.let { value ->
                val array = value as? JsonArray
                    ?: throw AiValidationException("模块 params 必须是数组。")
                if (array.size > 8) throw AiValidationException("模块参数最多 8 个。")
                array.map { item ->
                    item.stringValue()?.takeIf { identifierRegex.matches(it) }
                        ?: throw AiValidationException("模块参数名必须是合法标识符。")
                }.also {
                    if (it.size != it.toSet().size) throw AiValidationException("模块参数名不能重复。")
                }
            }.orEmpty()
            val blocks = (module["blocks"] as? JsonArray)
                ?: throw AiValidationException("模块 blocks 必须是数组。")
            if (blocks.size > 80) throw AiValidationException("单个模块最多 80 个积木。")
            ProjectModule(
                name = moduleName,
                params = params.ifEmpty { null },
                blocks = blocks.map { validateBlock(it, context, depth = 1) },
            )
        }

        if (context.count > 120) throw AiValidationException("项目超过 120 个积木上限。")

        return Project(
            id = id,
            name = name,
            targetVersion = targetVersion,
            runtime = runtime,
            root = root,
            modules = modules,
        )
    }

    private class Context {
        val ids = mutableSetOf<String>()
        var count = 0
    }

    private fun validateBlock(element: JsonElement, context: Context, depth: Int): Block {
        if (depth > 6) throw AiValidationException("积木嵌套超过 6 层安全上限。")
        context.count += 1
        val block = element as? JsonObject
            ?: throw AiValidationException("积木必须是 JSON 对象。")
        requireOnlyKeys(block, setOf("id", "type", "params", "body", "else", "catch"), "block")
        val id = block.stringValue("id")
            ?.takeIf { blockIdRegex.matches(it) }
            ?: throw AiValidationException("积木 id 格式无效。")
        if (!context.ids.add(id)) throw AiValidationException("积木 id 必须唯一：$id")
        val typeName = block.stringValue("type")
            ?: throw AiValidationException("积木 type 缺失。")
        val type = aiBlockTypes[typeName]
            ?: throw AiValidationException("不支持或不允许 AI 生成的积木类型：$typeName")

        val params = validateParams(type, block["params"])
        val body = validateBlocks(block["body"], context, depth)
        val elseBlocks = validateBlocks(block["else"], context, depth)
        val catchBlocks = validateBlocks(block["catch"], context, depth)

        return Block(
            id = id,
            type = type,
            params = params,
            body = body,
            elseBlocks = elseBlocks,
            catchBlocks = catchBlocks,
        )
    }

    private fun validateBlocks(
        element: JsonElement?,
        context: Context,
        depth: Int,
    ): List<Block>? {
        if (element == null || element is JsonNull) return null
        val array = element as? JsonArray
            ?: throw AiValidationException("积木槽位必须是数组。")
        if (array.size > 80) throw AiValidationException("单个槽位最多 80 个积木。")
        return array.map { validateBlock(it, context, depth + 1) }
    }

    private fun validateParams(type: BlockType, element: JsonElement?): Map<String, JsonElement> {
        if (element == null || element is JsonNull) return emptyMap()
        val objectValue = element as? JsonObject
            ?: throw AiValidationException("${type.wireName}.params 必须是对象。")
        val allowed = allowedParams[type.wireName].orEmpty()
        objectValue.keys.forEach { key ->
            if (key !in allowed) {
                throw AiValidationException("${type.wireName} 不支持参数 '$key'。")
            }
        }
        objectValue.forEach { (key, value) ->
            when {
                value is JsonNull -> throw AiValidationException("${type.wireName}.$key 不能为 null。")
                value !is JsonPrimitive -> throw AiValidationException("${type.wireName}.$key 必须是字符串、数字或布尔值。")
                value.isString -> if ((value.contentOrNull ?: "").length > 1200) {
                    throw AiValidationException("${type.wireName}.$key 文本过长。")
                }
                value.booleanOrNull == null && value.doubleOrNull == null -> {
                    throw AiValidationException("${type.wireName}.$key 值类型无效。")
                }
            }
            val number = value.doubleOrNull
            if (number != null && (!number.isFinite() || number < -1_000_000 || number > 1_000_000)) {
                throw AiValidationException("${type.wireName}.$key 数值超出安全范围。")
            }
        }

        when (type) {
            BlockType.IF, BlockType.WHILE_GUARD -> {
                val condition = objectValue["condition"]
                if (condition != null) {
                    val text = condition.stringValue()
                        ?: throw AiValidationException("condition 必须是字符串。")
                    if (!isSafeCondition(text)) {
                        throw AiValidationException("condition 只能使用受限的非执行表达式。")
                    }
                }
            }

            BlockType.FOR_OF -> {
                objectValue["item"]?.let {
                    val name = it.stringValue()
                        ?: throw AiValidationException("forOf.item 必须是字符串。")
                    if (!identifierRegex.matches(name)) {
                        throw AiValidationException("forOf.item 必须是简单 JavaScript 标识符。")
                    }
                }
                objectValue["list"]?.let {
                    val list = it.stringValue()
                        ?: throw AiValidationException("forOf.list 必须是字符串。")
                    if (!isSafeListExpression(list)) {
                        throw AiValidationException("forOf.list 必须是标识符或标量 JSON 数组。")
                    }
                }
            }

            BlockType.OCR -> {
                val engine = objectValue["engine"]?.stringValue()
                if (engine != null && engine !in setOf("mlkit", "paddle", "rapid")) {
                    throw AiValidationException("不支持的 OCR 引擎：$engine")
                }
            }

            BlockType.INTENT -> {
                val url = objectValue["url"]?.stringValue()
                if (url != null && !Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)) {
                    throw AiValidationException("Intent URL 必须使用 http 或 https。")
                }
            }

            else -> Unit
        }

        return objectValue.mapValues { it.value }
    }

    fun isSafeCondition(value: String): Boolean =
        value.isNotEmpty() &&
            value.length <= 160 &&
            safeExpressionCharacters.matches(value) &&
            !unsafeExpressionTokens.containsMatchIn(value) &&
            !functionCall.containsMatchIn(value)

    private fun isSafeListExpression(value: String): Boolean {
        val trimmed = value.trim()
        if (identifierRegex.matches(trimmed)) return true
        val parsed = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() as? JsonArray ?: return false
        if (parsed.size > 100) return false
        return parsed.all { item ->
            item is JsonPrimitive && item !is JsonNull
        }
    }

    private fun requireOnlyKeys(obj: JsonObject, allowed: Set<String>, context: String) {
        val unknown = obj.keys - allowed
        if (unknown.isNotEmpty()) {
            throw AiValidationException("$context 包含不支持的字段：${unknown.joinToString(", ")}")
        }
    }

    private fun JsonObject.stringValue(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonElement.stringValue(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun extractJsonCandidate(text: String): String {
        val trimmed = text.trim()
        val fenced = Regex("^```(?:json)?\\s*([\\s\\S]*?)\\s*```$", RegexOption.IGNORE_CASE)
            .find(trimmed)
        if (fenced != null) return fenced.groupValues[1].trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
        val first = trimmed.indexOf('{')
        val last = trimmed.lastIndexOf('}')
        if (first < 0 || last <= first) {
            throw AiValidationException("AI 返回内容不是有效 JSON。")
        }
        return trimmed.substring(first, last + 1)
    }
}
