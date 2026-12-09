package autojs6.mobile.studio.core.inspector

/** Screen-space rectangle in pixels. */
data class NodeBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val isValid: Boolean get() = right > left && bottom > top
    val area: Long get() = if (isValid) width.toLong() * height else 0L
    fun contains(x: Int, y: Int): Boolean = isValid && x in left until right && y in top until bottom
    fun asAutoJs(): String = "[$left,$top][$right,$bottom]"

    companion object {
        val EMPTY = NodeBounds(0, 0, 0, 0)
    }
}

/**
 * One accessibility node in a parsed inspector tree. Nodes live in a flat list
 * ([InspectorTree.nodes]); [index] is the position in that list and
 * [parentIndex]/[childIndices] encode the hierarchy.
 */
data class InspectorNode(
    val index: Int,
    val parentIndex: Int,
    val depth: Int,
    val indexInParent: Int,
    val className: String,
    val packageName: String = "",
    val text: String = "",
    val desc: String = "",
    val id: String = "",
    val bounds: NodeBounds = NodeBounds.EMPTY,
    val clickable: Boolean = false,
    val longClickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val childIndices: List<Int> = emptyList(),
) {
    val shortClass: String get() = className.substringAfterLast('.').ifBlank { "View" }
    /** id without the `package:id/` prefix, as AutoJs6 id() accepts either form. */
    val shortId: String get() = id.substringAfter(":id/", id)
    val label: String
        get() = when {
            text.isNotBlank() -> text.trim()
            desc.isNotBlank() -> desc.trim()
            id.isNotBlank() -> shortId
            else -> shortClass
        }
}

/** Where a tree came from. */
enum class InspectorSource { NATIVE, MCP }

data class InspectorTree(
    val nodes: List<InspectorNode>,
    val packageName: String = "",
    val source: InspectorSource = InspectorSource.NATIVE,
    val truncated: Boolean = false,
) {
    val roots: List<InspectorNode> get() = nodes.filter { it.parentIndex < 0 }
    fun node(index: Int): InspectorNode? = nodes.getOrNull(index)
    fun children(node: InspectorNode): List<InspectorNode> = node.childIndices.mapNotNull { nodes.getOrNull(it) }

    /** Ancestor chain from the root down to (and including) [node]. */
    fun path(node: InspectorNode): List<InspectorNode> {
        val out = ArrayDeque<InspectorNode>()
        var cur: InspectorNode? = node
        var guard = 0
        while (cur != null && guard++ < 256) {
            out.addFirst(cur)
            cur = nodes.getOrNull(cur.parentIndex)
        }
        return out.toList()
    }

    /** Smallest valid node whose bounds contain the point (deepest wins on ties). */
    fun hitTest(x: Int, y: Int): InspectorNode? = nodes
        .filter { it.bounds.contains(x, y) }
        .minWithOrNull(compareBy<InspectorNode> { it.bounds.area }.thenByDescending { it.depth })

    /** Case-insensitive search over text/desc/id/class. */
    fun search(query: String): List<InspectorNode> {
        val q = query.trim()
        if (q.isEmpty()) return nodes
        return nodes.filter {
            it.text.contains(q, true) || it.desc.contains(q, true) ||
                it.id.contains(q, true) || it.className.contains(q, true)
        }
    }

    companion object {
        val EMPTY = InspectorTree(emptyList())
    }
}
