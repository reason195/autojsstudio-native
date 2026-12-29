package autojs6.mobile.studio.core.record

import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import kotlinx.serialization.json.JsonElement

/**
 * 操作录制 → 积木转换（纯逻辑，无 Android 依赖，可单测）。
 *
 * 无障碍事件先被 [RecordedEvent] 化，再由 [RecorderConverter] 转为线性积木：
 * - 点击优先选择器（id > text > desc），没有可用选择器时回退到坐标点击；
 * - 长点击同理；
 * - 输入文本在相邻同目标输入合并后生成 SET_TEXT；
 * - 滚动优先生成坐标滑动，没有起止点时忽略；
 * - 系统返回生成 BACK；窗口切换生成 SLEEP 占位等待（等待目标窗口），并去重连续窗口切换。
 */
data class RecordedEvent(
    /** CLICK / LONG_CLICK / SET_TEXT / SCROLL / BACK / HOME / WINDOW */
    val kind: String,
    val packageName: String = "",
    val text: String = "",
    val description: String = "",
    val viewId: String = "",
    val className: String = "",
    val centerX: Int = 0,
    val centerY: Int = 0,
    val fromX: Int = 0,
    val fromY: Int = 0,
    val toX: Int = 0,
    val toY: Int = 0,
    val durationMs: Long = 0,
    val atMs: Long = 0,
) {
    companion object {
        const val CLICK = "CLICK"
        const val LONG_CLICK = "LONG_CLICK"
        const val SET_TEXT = "SET_TEXT"
        const val SCROLL = "SCROLL"
        const val BACK = "BACK"
        const val HOME = "HOME"
        const val WINDOW = "WINDOW"
    }
}

data class RecordResult(val blocks: List<Block>, val skipped: Int) {
    val total: Int get() = blocks.size
}

object RecorderConverter {

    const val MAX_BLOCKS = 500
    const val DEFAULT_TIMEOUT_MS = 3000L
    const val WINDOW_WAIT_MS = 1200L

    fun convert(events: List<RecordedEvent>): RecordResult {
        val blocks = mutableListOf<Block>()
        var skipped = 0
        var seq = 0
        fun nextId(prefix: String): String = "$prefix" + (++seq).toString().padStart(3, '0')

        // 输入合并：相邻同目标（包名+viewId/text/desc）的 SET_TEXT 只保留最后一次文本。
        val merged = mutableListOf<RecordedEvent>()
        for (event in events) {
            val last = merged.lastOrNull()
            if (event.kind == RecordedEvent.SET_TEXT && last != null && last.kind == RecordedEvent.SET_TEXT &&
                sameTarget(last, event)
            ) {
                merged[merged.lastIndex] = event
                continue
            }
            merged += event
        }

        var lastWindowPackage: String? = null
        var lastEmitted: RecordedEvent? = null
        for (event in merged) {
            if (blocks.size >= MAX_BLOCKS) { skipped += merged.size - merged.indexOf(event); break }
            // 同一次滚动/点击会在系统里重复投递多条事件：连续且参数一致时只生成一块。
            if (lastEmitted != null && isSameGesture(lastEmitted, event)) { skipped++; continue }
            val produced: Block? = when (event.kind) {
                RecordedEvent.CLICK, RecordedEvent.LONG_CLICK ->
                    clickBlock(nextId("rec_click_"), event, long = event.kind == RecordedEvent.LONG_CLICK)
                RecordedEvent.SET_TEXT -> {
                    if (event.text.isBlank() && selectorParams(event).isEmpty()) null else {
                        val params = selectorParams(event).toMutableMap()
                        params["input"] = jsonText(event.text)
                        params["timeout"] = jsonNumber(DEFAULT_TIMEOUT_MS)
                        Block(nextId("rec_text_"), BlockType.SET_TEXT_SELECTOR, params)
                    }
                }
                RecordedEvent.SCROLL -> {
                    if (event.fromX == event.toX && event.fromY == event.toY) null else {
                        val duration = event.durationMs.takeIf { it > 0 } ?: 450L
                        Block(
                            nextId("rec_swipe_"), BlockType.SWIPE,
                            mapOf(
                                "x1" to jsonNumber(event.fromX), "y1" to jsonNumber(event.fromY),
                                "x2" to jsonNumber(event.toX), "y2" to jsonNumber(event.toY),
                                "duration" to jsonNumber(duration),
                            ),
                        )
                    }
                }
                RecordedEvent.BACK -> Block(nextId("rec_back_"), BlockType.BACK)
                RecordedEvent.HOME -> Block(nextId("rec_home_"), BlockType.HOME)
                RecordedEvent.WINDOW -> {
                    val pkg = event.packageName.trim()
                    if (pkg.isEmpty() || pkg == lastWindowPackage) null else {
                        lastWindowPackage = pkg
                        Block(nextId("rec_wait_"), BlockType.SLEEP, mapOf("ms" to jsonNumber(WINDOW_WAIT_MS)))
                    }
                }
                else -> null
            }
            if (produced == null) {
                skipped++
            } else {
                blocks += produced
                lastEmitted = event
            }
        }
        return RecordResult(blocks, skipped)
    }

    private fun isSameGesture(a: RecordedEvent, b: RecordedEvent): Boolean {
        if (a.kind != b.kind) return false
        return when (a.kind) {
            RecordedEvent.SCROLL ->
                a.fromX == b.fromX && a.fromY == b.fromY && a.toX == b.toX && a.toY == b.toY
            RecordedEvent.CLICK, RecordedEvent.LONG_CLICK ->
                a.centerX == b.centerX && a.centerY == b.centerY && a.text == b.text &&
                    a.viewId == b.viewId && a.description == b.description
            else -> false
        }
    }

    private fun sameTarget(a: RecordedEvent, b: RecordedEvent): Boolean =
        a.packageName == b.packageName &&
            ((a.viewId.isNotBlank() && a.viewId == b.viewId) ||
                (a.text.isNotBlank() && a.text == b.text) ||
                (a.description.isNotBlank() && a.description == b.description))

    private fun shortId(viewId: String): String = viewId.substringAfter(":id/", viewId).trim()

    /** Selector params in CodeGen priority order (id > desc > text); empty when nothing usable. */
    private fun selectorParams(event: RecordedEvent): Map<String, JsonElement> {
        val id = shortId(event.viewId)
        return when {
            id.isNotBlank() -> mapOf("id" to jsonText(id))
            event.description.isNotBlank() -> mapOf("desc" to jsonText(event.description.trim()))
            event.text.isNotBlank() -> mapOf("text" to jsonText(event.text.trim()))
            event.className.isNotBlank() -> mapOf("className" to jsonText(event.className.trim()))
            else -> emptyMap()
        }
    }

    private fun clickBlock(id: String, event: RecordedEvent, long: Boolean): Block? {
        val selector = selectorParams(event)
        if (selector.isNotEmpty()) {
            val type = if (long) BlockType.LONG_CLICK_SELECTOR else BlockType.CLICK_SELECTOR
            return Block(id, type, selector + ("timeout" to jsonNumber(DEFAULT_TIMEOUT_MS)))
        }
        if (event.centerX <= 0 || event.centerY <= 0) return null
        val params = mutableMapOf<String, JsonElement>(
            "x" to jsonNumber(event.centerX),
            "y" to jsonNumber(event.centerY),
        )
        if (long) params["longPressMs"] = jsonNumber(600)
        return Block(id, BlockType.CLICK_POINT, params)
    }

    /** 在目标项目根部追加录制积木；id 由 BlockTreeOps 克隆时再去重。 */
    fun appendTo(project: Project, blocks: List<Block>): Project =
        project.copy(root = project.root + blocks)
}
