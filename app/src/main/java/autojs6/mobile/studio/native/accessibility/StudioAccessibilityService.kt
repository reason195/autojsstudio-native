package autojs6.mobile.studio.native.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

data class NodeSnapshot(
    val text: String,
    val description: String,
    val viewId: String,
    val className: String,
    val packageName: String,
    val bounds: Rect,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val depth: Int,
)

/**
 * Real AccessibilityService implementation. Users must enable it in system
 * settings; declaring it in the manifest does not grant access. It reads the
 * active window only on demand (no constant tree dumps).
 */
class StudioAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun dumpNodes(maxDepth: Int = 12, maxNodes: Int = 80): List<NodeSnapshot> {
        val root = rootInActiveWindow ?: return emptyList()
        val result = mutableListOf<NodeSnapshot>()
        walk(root, maxDepth.coerceIn(1, 20), maxNodes.coerceIn(1, 200)) { node, depth ->
            result += snapshot(node, depth)
        }
        return result
    }

    fun findNodes(
        text: String? = null,
        description: String? = null,
        viewId: String? = null,
        className: String? = null,
        limit: Int = 40,
    ): List<NodeSnapshot> {
        val root = rootInActiveWindow ?: return emptyList()
        val result = mutableListOf<NodeSnapshot>()
        val textQuery = text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val descQuery = description?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val idQuery = viewId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val classQuery = className?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        walk(root, 20, 400) { node, depth ->
            if (result.size >= limit.coerceIn(1, 80)) return@walk
            val hayText = node.text?.toString().orEmpty()
            val hayDesc = node.contentDescription?.toString().orEmpty()
            val hayId = node.viewIdResourceName.orEmpty()
            val hayClass = node.className?.toString().orEmpty()
            val matches = (textQuery == null || hayText.lowercase().contains(textQuery)) &&
                (descQuery == null || hayDesc.lowercase().contains(descQuery)) &&
                (idQuery == null || hayId.lowercase().contains(idQuery)) &&
                (classQuery == null || hayClass.lowercase().contains(classQuery))
            if (matches && (textQuery != null || descQuery != null || idQuery != null || classQuery != null)) {
                result += snapshot(node, depth)
            }
        }
        return result
    }

    fun clickByQuery(
        text: String? = null,
        description: String? = null,
        viewId: String? = null,
    ): Boolean {
        val node = findFirstNode(text, description, viewId) ?: return false
        return clickNode(node)
    }

    fun setTextByQuery(target: String?, newText: String): Boolean {
        val node = findFirstEditableNode(target) ?: return false
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return true
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
    }

    fun scroll(forward: Boolean = true): Boolean {
        val root = rootInActiveWindow ?: return false
        var scrollable: AccessibilityNodeInfo? = null
        walk(root, 12, 200) { node, _ ->
            if (scrollable == null && node.isScrollable) scrollable = node
        }
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        return scrollable?.performAction(action) ?: false
    }

    fun globalBack(): Boolean =
        performGlobalAction(GLOBAL_ACTION_BACK)

    fun globalHome(): Boolean =
        performGlobalAction(GLOBAL_ACTION_HOME)

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 90)
        return dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            null,
            null,
        )
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(80, 5000))
        return dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            null,
            null,
        )
    }

    fun currentPackage(): String? = rootInActiveWindow?.packageName?.toString()

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {
            val candidate = current
            if (candidate != null && candidate.isClickable) {
                if (candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            current = candidate?.parent
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return if (rect.width() > 0 && rect.height() > 0) {
            tap(rect.exactCenterX(), rect.exactCenterY())
        } else {
            false
        }
    }

    private fun findFirstNode(
        text: String?,
        description: String?,
        viewId: String?,
    ): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        var match: AccessibilityNodeInfo? = null
        val textQuery = text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val descQuery = description?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val idQuery = viewId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        walk(root, 20, 400) { node, _ ->
            if (match == null) {
                val hayText = node.text?.toString().orEmpty().lowercase()
                val hayDesc = node.contentDescription?.toString().orEmpty().lowercase()
                val hayId = node.viewIdResourceName.orEmpty().lowercase()
                val ok = (textQuery == null || hayText.contains(textQuery)) &&
                    (descQuery == null || hayDesc.contains(descQuery)) &&
                    (idQuery == null || hayId.contains(idQuery))
                if (ok && (textQuery != null || descQuery != null || idQuery != null)) {
                    match = node
                }
            }
        }
        return match
    }

    private fun findFirstEditableNode(target: String?): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        var match: AccessibilityNodeInfo? = null
        val query = target?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        walk(root, 20, 400) { node, _ ->
            if (match == null && node.isEditable) {
                val text = node.text?.toString().orEmpty().lowercase()
                val desc = node.contentDescription?.toString().orEmpty().lowercase()
                val id = node.viewIdResourceName.orEmpty().lowercase()
                if (query == null || text.contains(query) || desc.contains(query) || id.contains(query)) {
                    match = node
                }
            }
        }
        return match
    }

    private fun snapshot(node: AccessibilityNodeInfo, depth: Int): NodeSnapshot {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return NodeSnapshot(
            text = node.text?.toString().orEmpty(),
            description = node.contentDescription?.toString().orEmpty(),
            viewId = node.viewIdResourceName.orEmpty(),
            className = node.className?.toString().orEmpty(),
            packageName = node.packageName?.toString().orEmpty(),
            bounds = bounds,
            clickable = node.isClickable,
            editable = node.isEditable,
            scrollable = node.isScrollable,
            depth = depth,
        )
    }

    private fun walk(
        root: AccessibilityNodeInfo,
        maxDepth: Int,
        maxNodes: Int,
        visitor: (AccessibilityNodeInfo, Int) -> Unit,
    ) {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(root to 0)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = queue.removeFirst()
            visited += 1
            visitor(node, depth)
            if (depth >= maxDepth) continue
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                queue.addLast(child to depth + 1)
            }
        }
    }

    companion object {
        @Volatile
        var instance: StudioAccessibilityService? = null
            internal set

        fun isConnected(): Boolean = instance != null
    }
}
