package autojs6.mobile.studio.core.inspector

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Tolerant parser for UI dumps from both the native accessibility service
 * (`native_ui_dump`) and remote MCP device tools (AutoJs6 bridge `ui_dump`).
 *
 * Accepted shapes:
 *  - `{ nodes: [...] }`, `{ tree: {...} }`, `{ root: {...} }`, a bare array or a bare node;
 *  - nested nodes via `children`, or a flat list carrying `depth` (hierarchy rebuilt with a stack);
 *  - bounds as `{left,top,right,bottom}`, `[l,t,r,b]`, or the string `"[l,t][r,b]"` / `"l,t,r,b"`;
 *  - MCP text content wrappers (`content: [{type:"text", text:"{json}"}]`).
 */
object InspectorTreeParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String, source: InspectorSource = InspectorSource.NATIVE): InspectorTree {
        val element = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return InspectorTree.EMPTY
        return parse(element, source)
    }

    fun parse(element: JsonElement, source: InspectorSource = InspectorSource.NATIVE): InspectorTree {
        val unwrapped = unwrapMcp(element)
        val obj = unwrapped as? JsonObject
        val pkg = obj?.str("package", "packageName").orEmpty()
        val truncated = obj?.bool("truncated") ?: false
        val rawNodes: List<JsonObject> = when {
            unwrapped is JsonArray -> unwrapped.filterIsInstance<JsonObject>()
            obj == null -> emptyList()
            obj["nodes"] is JsonArray -> (obj["nodes"] as JsonArray).filterIsInstance<JsonObject>()
            obj["tree"] != null -> listOfNotNull(obj["tree"] as? JsonObject) + ((obj["tree"] as? JsonArray)?.filterIsInstance<JsonObject>() ?: emptyList())
            obj["root"] is JsonObject -> listOf(obj["root"] as JsonObject)
            obj["data"] != null -> return parse(obj["data"]!!, source).copy(source = source)
            else -> listOf(obj)
        }
        val builder = Builder()
        val nested = rawNodes.any { it["children"] is JsonArray }
        if (nested) {
            rawNodes.forEachIndexed { i, n -> builder.addNested(n, -1, 0, i) }
        } else {
            builder.addFlat(rawNodes)
        }
        return InspectorTree(builder.build(), pkg.ifBlank { builder.firstPackage() }, source, truncated)
    }

    private fun unwrapMcp(element: JsonElement): JsonElement {
        val obj = element as? JsonObject ?: return element
        val content = obj["content"] as? JsonArray ?: (obj["structuredContent"]?.let { return unwrapMcp(it) } ?: return element)
        val text = content.filterIsInstance<JsonObject>().firstNotNullOfOrNull { it.str("text") } ?: return element
        return runCatching { unwrapMcp(json.parseToJsonElement(text)) }.getOrDefault(element)
    }

    private class Draft(val node: InspectorNode, val children: MutableList<Int> = mutableListOf())

    private class Builder {
        val drafts = mutableListOf<Draft>()

        fun firstPackage(): String = drafts.firstOrNull { it.node.packageName.isNotBlank() }?.node?.packageName.orEmpty()

        fun add(o: JsonObject, parent: Int, depth: Int, indexInParent: Int): Int {
            val idx = drafts.size
            drafts += Draft(nodeOf(o, idx, parent, depth, indexInParent))
            if (parent >= 0) drafts[parent].children += idx
            return idx
        }

        fun addNested(o: JsonObject, parent: Int, depth: Int, indexInParent: Int) {
            if (drafts.size >= MAX_NODES) return
            val idx = add(o, parent, depth, indexInParent)
            (o["children"] as? JsonArray)?.filterIsInstance<JsonObject>()?.forEachIndexed { i, c ->
                addNested(c, idx, depth + 1, i)
            }
        }

        fun addFlat(list: List<JsonObject>) {
            val stack = ArrayList<Int>() // stack[d] = draft index of last node at depth d
            for (o in list.take(MAX_NODES)) {
                val explicitParent = o.int("parentIndex", "parent")
                val depth = (o.int("depth") ?: 0).coerceAtLeast(0)
                val parent = when {
                    explicitParent != null && explicitParent in drafts.indices -> explicitParent
                    explicitParent != null && explicitParent < 0 && depth == 0 -> -1
                    depth == 0 -> -1
                    else -> stack.getOrNull((depth - 1).coerceAtMost(stack.size - 1)) ?: -1
                }
                val siblingIndex = o.int("indexInParent", "index")
                    ?: if (parent >= 0) drafts[parent].children.size else drafts.count { it.node.parentIndex < 0 }
                val realDepth = if (parent >= 0) drafts[parent].node.depth + 1 else 0
                val idx = add(o, parent, realDepth, siblingIndex)
                while (stack.size > realDepth) stack.removeAt(stack.size - 1)
                stack += idx
            }
        }

        fun build(): List<InspectorNode> = drafts.map { it.node.copy(childIndices = it.children.toList()) }
    }

    private fun nodeOf(o: JsonObject, idx: Int, parent: Int, depth: Int, indexInParent: Int) = InspectorNode(
        index = idx,
        parentIndex = parent,
        depth = depth,
        indexInParent = indexInParent,
        className = o.str("className", "class", "clazz").orEmpty(),
        packageName = o.str("packageName", "package", "pkg").orEmpty(),
        text = o.str("text").orEmpty(),
        desc = o.str("desc", "description", "contentDescription", "content-desc").orEmpty(),
        id = o.str("id", "viewId", "resourceId", "resource-id", "viewIdResourceName").orEmpty(),
        bounds = parseBounds(o["bounds"] ?: o["rect"]) ?: boundsFromFields(o) ?: NodeBounds.EMPTY,
        clickable = o.bool("clickable") ?: false,
        longClickable = o.bool("longClickable", "long-clickable") ?: false,
        editable = o.bool("editable") ?: false,
        scrollable = o.bool("scrollable") ?: false,
    )

    private val NUMBER = Regex("-?\\d+(?:\\.\\d+)?")

    fun parseBounds(e: JsonElement?): NodeBounds? = when (e) {
        null -> null
        is JsonObject -> boundsFromFields(e)
        is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull?.toInt() }
            .takeIf { it.size >= 4 }?.let { NodeBounds(it[0], it[1], it[2], it[3]) }
        is JsonPrimitive -> e.contentOrNull?.let { s ->
            NUMBER.findAll(s).map { it.value.toDouble().toInt() }.toList()
                .takeIf { it.size >= 4 }?.let { NodeBounds(it[0], it[1], it[2], it[3]) }
        }
    }

    private fun boundsFromFields(o: JsonObject): NodeBounds? {
        val l = o.int("left") ?: return null
        val t = o.int("top") ?: return null
        val r = o.int("right") ?: o.int("width")?.let { l + it } ?: return null
        val b = o.int("bottom") ?: o.int("height")?.let { t + it } ?: return null
        return NodeBounds(l, t, r, b)
    }

    private fun JsonObject.str(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { (this[it] as? JsonPrimitive)?.takeIf { p -> p.isString || p.contentOrNull != "null" }?.contentOrNull }

    private fun JsonObject.int(vararg keys: String): Int? =
        keys.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }?.toInt() }

    private fun JsonObject.bool(vararg keys: String): Boolean? =
        keys.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() } }

    const val MAX_NODES = 2000
}
