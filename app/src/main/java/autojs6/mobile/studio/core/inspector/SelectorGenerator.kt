package autojs6.mobile.studio.core.inspector

import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText

/** Operation to perform on the selected node. */
enum class InspectorAction { CLICK, LONG_CLICK, SET_TEXT, WAIT_FOR }

/** Strategy tiers, in priority order. */
enum class SelectorStrategy { ID, TEXT, DESC, CLASS_DEPTH_INDEX, COORDINATES }

/**
 * A located selector for one node. [expression] is an AutoJs6 selector
 * expression (e.g. `id("btn")`), empty for [SelectorStrategy.COORDINATES].
 */
data class SelectorCandidate(
    val strategy: SelectorStrategy,
    val expression: String,
    val unique: Boolean,
    val x: Int = 0,
    val y: Int = 0,
)

data class InspectorScript(
    val candidate: SelectorCandidate,
    val action: InspectorAction,
    val code: String,
    val blocks: List<Block>,
)

/**
 * Selector strategy: unique id → unique text → unique desc → className+depth+indexInParent
 * (unique) → bounds center coordinates. A non-unique id/text/desc is still offered as a
 * candidate (marked unique=false) but is never the primary choice when a unique one exists.
 */
object SelectorGenerator {
    const val DEFAULT_TIMEOUT_MS = 3000L
    const val LONG_PRESS_MS = 600L

    fun candidates(tree: InspectorTree, target: InspectorNode): List<SelectorCandidate> {
        val out = mutableListOf<SelectorCandidate>()
        val nodes = tree.nodes
        if (target.id.isNotBlank()) {
            out += SelectorCandidate(SelectorStrategy.ID, "id(${quote(target.shortId)})", nodes.count { it.id == target.id } == 1)
        }
        if (target.text.isNotBlank()) {
            out += SelectorCandidate(SelectorStrategy.TEXT, "text(${quote(target.text)})", nodes.count { it.text == target.text } == 1)
        }
        if (target.desc.isNotBlank()) {
            out += SelectorCandidate(SelectorStrategy.DESC, "desc(${quote(target.desc)})", nodes.count { it.desc == target.desc } == 1)
        }
        if (target.className.isNotBlank() && target.indexInParent >= 0) {
            val unique = nodes.count {
                it.className == target.className && it.depth == target.depth && it.indexInParent == target.indexInParent
            } == 1
            out += SelectorCandidate(
                SelectorStrategy.CLASS_DEPTH_INDEX,
                "className(${quote(target.className)}).depth(${target.depth}).indexInParent(${target.indexInParent})",
                unique,
            )
        }
        if (target.bounds.isValid) {
            out += SelectorCandidate(SelectorStrategy.COORDINATES, "", true, target.bounds.centerX, target.bounds.centerY)
        }
        return out
    }

    /** Best candidate: first unique selector in priority order, else coordinates, else first non-unique. */
    fun best(tree: InspectorTree, target: InspectorNode): SelectorCandidate? {
        val all = candidates(tree, target)
        return all.firstOrNull { it.unique && it.strategy != SelectorStrategy.COORDINATES }
            ?: all.firstOrNull { it.strategy == SelectorStrategy.COORDINATES }
            ?: all.firstOrNull()
    }

    fun script(
        tree: InspectorTree,
        target: InspectorNode,
        action: InspectorAction,
        input: String = "",
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        candidate: SelectorCandidate? = null,
    ): InspectorScript? {
        val c = candidate ?: best(tree, target) ?: return null
        val code = code(c, action, input, timeoutMs)
        return InspectorScript(c, action, code, blocks(c, action, code, timeoutMs.coerceAtLeast(0), target, input))
    }

    fun code(c: SelectorCandidate, action: InspectorAction, input: String = "", timeoutMs: Long = DEFAULT_TIMEOUT_MS): String {
        val t = timeoutMs.coerceAtLeast(0)
        if (c.strategy == SelectorStrategy.COORDINATES) {
            return when (action) {
                InspectorAction.CLICK -> "click(${c.x}, ${c.y});"
                InspectorAction.LONG_CLICK -> "press(${c.x}, ${c.y}, $LONG_PRESS_MS);"
                InspectorAction.SET_TEXT -> "click(${c.x}, ${c.y});\nsleep(300);\nsetText(${quote(input)});"
                InspectorAction.WAIT_FOR -> "sleep($t);"
            }
        }
        val e = c.expression
        return when (action) {
            InspectorAction.CLICK -> "$e.findOne($t).click();"
            InspectorAction.LONG_CLICK -> "$e.findOne($t).longClick();"
            InspectorAction.SET_TEXT -> "$e.findOne($t).setText(${quote(input)});"
            InspectorAction.WAIT_FOR -> "if (!$e.findOne($t)) {\n  throw new Error(${quote("等待控件超时: " + e)});\n}"
        }
    }

    private fun blocks(c: SelectorCandidate, action: InspectorAction, code: String, timeoutMs: Long, target: InspectorNode, input: String): List<Block> {
        val id = "insp_" + Integer.toHexString((code + target.index + System.nanoTime()).hashCode()).takeLast(6)
        if (c.strategy == SelectorStrategy.COORDINATES) {
            val point = mapOf("x" to jsonNumber(c.x), "y" to jsonNumber(c.y))
            return when (action) {
                InspectorAction.CLICK -> listOf(Block(id, BlockType.CLICK_POINT, point))
                InspectorAction.LONG_CLICK -> listOf(Block(id, BlockType.CLICK_POINT, point + ("longPressMs" to jsonNumber(LONG_PRESS_MS))))
                InspectorAction.WAIT_FOR -> listOf(Block(id, BlockType.SLEEP, mapOf("ms" to jsonNumber(timeoutMs))))
                InspectorAction.SET_TEXT -> listOf(Block(id, BlockType.RAW_JS, mapOf(RAW_JS_PARAM to jsonText(code))))
            }
        }
        val params = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        when (c.strategy) {
            SelectorStrategy.ID -> params["id"] = jsonText(target.shortId)
            SelectorStrategy.TEXT -> params["text"] = jsonText(target.text)
            SelectorStrategy.DESC -> params["desc"] = jsonText(target.desc)
            else -> {
                params["className"] = jsonText(target.className)
                params["depth"] = jsonNumber(target.depth)
                params["indexInParent"] = jsonNumber(target.indexInParent)
            }
        }
        params["timeout"] = jsonNumber(timeoutMs)
        val type = when (action) {
            InspectorAction.CLICK -> BlockType.CLICK_SELECTOR
            InspectorAction.LONG_CLICK -> BlockType.LONG_CLICK_SELECTOR
            InspectorAction.SET_TEXT -> BlockType.SET_TEXT_SELECTOR
            InspectorAction.WAIT_FOR -> BlockType.WAIT_FOR_SELECTOR
        }
        if (action == InspectorAction.SET_TEXT) params["input"] = jsonText(input)
        return listOf(Block(id, type, params))
    }

    internal const val RAW_JS_PARAM = "code"

    fun quote(value: String): String {
        val sb = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\u2028' -> sb.append("\\u2028")
                '\u2029' -> sb.append("\\u2029")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        return sb.append('"').toString()
    }
}
