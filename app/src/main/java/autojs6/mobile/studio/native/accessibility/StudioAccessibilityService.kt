package autojs6.mobile.studio.native.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import autojs6.mobile.studio.core.record.RecordedEvent
import java.util.concurrent.CopyOnWriteArrayList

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
    /** Position among the parent's children; -1 when unknown (root or legacy dump). */
    val indexInParent: Int = -1,
    /** Index of the parent in the returned list; -1 for the root or when unknown. */
    val parentIndex: Int = -1,
    val longClickable: Boolean = false,
)

/**
 * Real AccessibilityService implementation. Users must enable it in system
 * settings; declaring it in the manifest does not grant access. It reads the
 * active window only on demand (no constant tree dumps).
 *
 * Every AccessibilityNodeInfo obtained during a query is tracked in a pool and
 * recycled afterwards (no-op on API 33+), and tree walks are bounded by a
 * wall-clock timeout so a huge or hung window cannot block the caller.
 */
class StudioAccessibilityService : AccessibilityService() {

    @Volatile
    private var lastWalkTimedOut = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !recording) return
        val recorded = event.toRecordedEvent() ?: return
        recordedEvents += recorded
        if (recordedEvents.size > MAX_RECORDED_EVENTS) {
            recordedEvents.removeAt(0)
        }
    }

    private fun AccessibilityEvent.toRecordedEvent(): RecordedEvent? = runCatching {
        val pkg = packageName?.toString().orEmpty()
        val now = System.currentTimeMillis()
        when (eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> clickEvent(pkg, long = false, now)
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> clickEvent(pkg, long = true, now)
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val text = text?.firstOrNull()?.toString().orEmpty()
                if (text.isEmpty()) null else {
                    val node = source ?: return@runCatching null
                    val snapshot = runCatching { snapshot(node, 0) }.getOrNull()
                    RecordedEvent(
                        kind = RecordedEvent.SET_TEXT,
                        packageName = pkg,
                        text = text,
                        description = snapshot?.description.orEmpty(),
                        viewId = snapshot?.viewId.orEmpty(),
                        className = snapshot?.className.orEmpty(),
                        centerX = snapshot?.bounds?.let { (it.left + it.right) / 2 } ?: 0,
                        centerY = snapshot?.bounds?.let { (it.top + it.bottom) / 2 } ?: 0,
                        atMs = now,
                    )
                }
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val node = source ?: return@runCatching null
                val rect = Rect()
                runCatching { node.getBoundsInScreen(rect) }
                val centerX = (rect.left + rect.right) / 2
                val centerY = (rect.top + rect.bottom) / 2
                if (centerX <= 0 || centerY <= 0) null else RecordedEvent(
                    kind = RecordedEvent.SCROLL,
                    packageName = pkg,
                    className = node.className?.toString().orEmpty(),
                    fromX = centerX, fromY = centerY + 300,
                    toX = centerX, toY = centerY - 300,
                    durationMs = 450,
                    atMs = now,
                )
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg.isBlank()) null else if (isLauncherPackage(pkg)) RecordedEvent(
                    kind = RecordedEvent.HOME,
                    packageName = pkg,
                    atMs = now,
                ) else RecordedEvent(
                    kind = RecordedEvent.WINDOW,
                    packageName = pkg,
                    atMs = now,
                )
            }
            else -> null
        }
    }.getOrNull()

    /** 系统桌面包名：窗口切到桌面时记为返回桌面，而不是普通窗口等待。 */
    private fun isLauncherPackage(pkg: String): Boolean = pkg in LAUNCHER_PACKAGES
    private fun AccessibilityEvent.clickEvent(pkg: String, long: Boolean, now: Long): RecordedEvent? {
        val node = source ?: return null
        val snapshot = runCatching { snapshot(node, 0) }.getOrNull() ?: return null
        // Prefer the most informative ancestor (clickable row) when the source is a plain label.
        var effective = snapshot
        var current = runCatching { node.parent }.getOrNull()
        var hops = 0
        while (current != null && hops < 3) {
            val parentSnapshot = runCatching { snapshot(current, 0) }.getOrNull() ?: break
            if (parentSnapshot.clickable || parentSnapshot.longClickable) {
                effective = parentSnapshot
                break
            }
            if (effective.text.isBlank() && effective.description.isBlank() && effective.viewId.isBlank()) {
                effective = parentSnapshot
            }
            current = runCatching { current.parent }.getOrNull()
            hops++
        }
        val rect = effective.bounds
        if (rect.width() <= 0 || rect.height() <= 0) return null
        return RecordedEvent(
            kind = if (long) RecordedEvent.LONG_CLICK else RecordedEvent.CLICK,
            packageName = pkg.ifBlank { effective.packageName },
            text = effective.text,
            description = effective.description,
            viewId = effective.viewId,
            className = effective.className,
            centerX = (rect.left + rect.right) / 2,
            centerY = (rect.top + rect.bottom) / 2,
            atMs = now,
        )
    }

    /** 录制开关与缓冲（仅服务进程内；停止时由 UI 层读取并清空）。 */
    @Volatile
    var recording: Boolean = false
        private set

    private val recordedEvents = CopyOnWriteArrayList<RecordedEvent>()

    fun startRecording() {
        recordedEvents.clear()
        recording = true
    }

    fun stopRecording(): List<RecordedEvent> {
        recording = false
        val out = recordedEvents.toList()
        recordedEvents.clear()
        return out
    }

    fun recordedCount(): Int = recordedEvents.size

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** True when the most recent tree walk stopped early because of the timeout. */
    fun lastQueryTimedOut(): Boolean = lastWalkTimedOut

    fun dumpNodes(maxDepth: Int = 12, maxNodes: Int = 80): List<NodeSnapshot> = withNodes { pool ->
        val root = activeRoot(pool) ?: return@withNodes emptyList()
        val result = mutableListOf<NodeSnapshot>()
        walk(root, maxDepth.coerceIn(1, 20), maxNodes.coerceIn(1, 200), pool) { node, depth ->
            result += snapshot(node, depth)
            true
        }
        result
    }

    /**
     * Structured tree dump for the inspector. Same BFS order as [dumpNodes] but
     * every snapshot carries parentIndex / indexInParent pointing into the
     * returned list. Bounded by [maxNodes] (1-2000) and the walk timeout.
     */
    fun dumpTree(maxDepth: Int = 20, maxNodes: Int = 600): List<NodeSnapshot> = withNodes { pool ->
        val root = activeRoot(pool) ?: return@withNodes emptyList()
        val depthLimit = maxDepth.coerceIn(1, 40)
        val nodeLimit = maxNodes.coerceIn(1, 2000)
        lastWalkTimedOut = false
        val deadline = SystemClock.uptimeMillis() + WALK_TIMEOUT_MS * 2
        val result = ArrayList<NodeSnapshot>()
        // node, depth, parentIndex, indexInParent
        val queue = ArrayDeque<TreeItem>()
        queue.addLast(TreeItem(root, 0, -1, -1))
        while (queue.isNotEmpty() && result.size < nodeLimit) {
            if (SystemClock.uptimeMillis() > deadline) {
                lastWalkTimedOut = true
                break
            }
            val item = queue.removeFirst()
            val myIndex = result.size
            result += snapshot(item.node, item.depth).copy(
                indexInParent = item.indexInParent,
                parentIndex = item.parentIndex,
            )
            if (item.depth >= depthLimit) continue
            val count = runCatching { item.node.childCount }.getOrDefault(0)
            for (index in 0 until count) {
                val child = runCatching { item.node.getChild(index) }.getOrNull() ?: continue
                pool += child
                queue.addLast(TreeItem(child, item.depth + 1, myIndex, index))
            }
        }
        if (queue.isNotEmpty()) lastWalkTimedOut = true
        result
    }

    private class TreeItem(
        val node: AccessibilityNodeInfo,
        val depth: Int,
        val parentIndex: Int,
        val indexInParent: Int,
    )

    fun longClickAt(x: Float, y: Float, durationMs: Long = 600): Boolean {
        if (!x.isFinite() || !y.isFinite() || x < 0f || y < 0f) return false
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(400, 5000))
        return runCatching {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }.getOrDefault(false)
    }

    fun findNodes(
        text: String? = null,
        description: String? = null,
        viewId: String? = null,
        className: String? = null,
        limit: Int = 40,
    ): List<NodeSnapshot> = withNodes { pool ->
        val root = activeRoot(pool) ?: return@withNodes emptyList()
        val result = mutableListOf<NodeSnapshot>()
        val textQuery = text.query()
        val descQuery = description.query()
        val idQuery = viewId.query()
        val classQuery = className.query()
        if (textQuery == null && descQuery == null && idQuery == null && classQuery == null) {
            return@withNodes emptyList()
        }
        val max = limit.coerceIn(1, 80)
        walk(root, 20, 400, pool) { node, depth ->
            val matches = textQuery.matches(node.text) &&
                descQuery.matches(node.contentDescription) &&
                idQuery.matches(node.viewIdResourceName) &&
                classQuery.matches(node.className)
            if (matches) result += snapshot(node, depth)
            result.size < max
        }
        result
    }

    fun clickByQuery(
        text: String? = null,
        description: String? = null,
        viewId: String? = null,
    ): Boolean = withNodes { pool ->
        val node = findFirstNode(pool, text, description, viewId) ?: return@withNodes false
        clickNode(node, pool)
    }

    fun setTextByQuery(target: String?, newText: String): Boolean = withNodes { pool ->
        val node = findFirstEditableNode(pool, target) ?: return@withNodes false
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return@withNodes true
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
    }

    fun scroll(forward: Boolean = true): Boolean = withNodes { pool ->
        val root = activeRoot(pool) ?: return@withNodes false
        var scrollable: AccessibilityNodeInfo? = null
        walk(root, 12, 200, pool) { node, _ ->
            if (node.isScrollable) scrollable = node
            scrollable == null
        }
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        scrollable?.performAction(action) ?: false
    }

    fun globalBack(): Boolean =
        performGlobalAction(GLOBAL_ACTION_BACK)

    fun globalHome(): Boolean =
        performGlobalAction(GLOBAL_ACTION_HOME)

    fun tap(x: Float, y: Float): Boolean {
        if (!x.isFinite() || !y.isFinite() || x < 0f || y < 0f) return false
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 90)
        return runCatching {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }.getOrDefault(false)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        if (listOf(x1, y1, x2, y2).any { !it.isFinite() || it < 0f }) return false
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(80, 5000))
        return runCatching {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }.getOrDefault(false)
    }

    fun currentPackage(): String? = withNodes { pool ->
        activeRoot(pool)?.packageName?.toString()
    }

    private fun clickNode(node: AccessibilityNodeInfo, pool: MutableList<AccessibilityNodeInfo>): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {
            val candidate = current ?: return@repeat
            if (candidate.isClickable &&
                runCatching { candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
            ) {
                return true
            }
            current = runCatching { candidate.parent }.getOrNull()?.also { pool += it }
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
        pool: MutableList<AccessibilityNodeInfo>,
        text: String?,
        description: String?,
        viewId: String?,
    ): AccessibilityNodeInfo? {
        val textQuery = text.query()
        val descQuery = description.query()
        val idQuery = viewId.query()
        if (textQuery == null && descQuery == null && idQuery == null) return null
        val root = activeRoot(pool) ?: return null
        var match: AccessibilityNodeInfo? = null
        walk(root, 20, 400, pool) { node, _ ->
            if (textQuery.matches(node.text) &&
                descQuery.matches(node.contentDescription) &&
                idQuery.matches(node.viewIdResourceName)
            ) {
                match = node
            }
            match == null
        }
        return match
    }

    private fun findFirstEditableNode(
        pool: MutableList<AccessibilityNodeInfo>,
        target: String?,
    ): AccessibilityNodeInfo? {
        val root = activeRoot(pool) ?: return null
        var match: AccessibilityNodeInfo? = null
        val query = target.query()
        walk(root, 20, 400, pool) { node, _ ->
            if (node.isEditable) {
                if (query == null || query.matches(node.text) ||
                    query.matches(node.contentDescription) || query.matches(node.viewIdResourceName)
                ) {
                    match = node
                }
            }
            match == null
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
            longClickable = node.isLongClickable,
        )
    }

    private fun activeRoot(pool: MutableList<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        pool += root
        return root
    }

    /** Breadth-first walk. [visitor] returns false to stop early. */
    private fun walk(
        root: AccessibilityNodeInfo,
        maxDepth: Int,
        maxNodes: Int,
        pool: MutableList<AccessibilityNodeInfo>,
        visitor: (AccessibilityNodeInfo, Int) -> Boolean,
    ) {
        lastWalkTimedOut = false
        val deadline = SystemClock.uptimeMillis() + WALK_TIMEOUT_MS
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(root to 0)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            if (SystemClock.uptimeMillis() > deadline) {
                lastWalkTimedOut = true
                break
            }
            val (node, depth) = queue.removeFirst()
            visited += 1
            if (!visitor(node, depth)) break
            if (depth >= maxDepth) continue
            val count = runCatching { node.childCount }.getOrDefault(0)
            for (index in 0 until count) {
                val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
                pool += child
                queue.addLast(child to depth + 1)
            }
        }
    }

    private inline fun <T> withNodes(block: (MutableList<AccessibilityNodeInfo>) -> T): T {
        val pool = ArrayList<AccessibilityNodeInfo>()
        try {
            return block(pool)
        } finally {
            pool.forEach { recycleQuietly(it) }
        }
    }

    @Suppress("DEPRECATION")
    private fun recycleQuietly(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < 33) runCatching { node.recycle() }
    }

    private fun String?.query(): String? = this?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun String?.matches(value: CharSequence?): Boolean =
        this == null || value?.toString().orEmpty().lowercase().contains(this)

    companion object {
        private const val WALK_TIMEOUT_MS = 1_500L
        private const val MAX_RECORDED_EVENTS = 2000
        private val LAUNCHER_PACKAGES = setOf(
            "com.android.launcher3", "com.google.android.apps.nexuslauncher",
            "com.meizu.flyme.launcher", "com.miui.home", "com.huawei.android.launcher",
            "com.oppo.launcher", "com.vivo.launcher",
        )

        @Volatile
        var instance: StudioAccessibilityService? = null
            internal set

        fun isConnected(): Boolean = instance != null
    }
}
