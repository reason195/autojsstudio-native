package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.inspector.InspectorNode
import autojs6.mobile.studio.core.inspector.InspectorSource
import autojs6.mobile.studio.core.inspector.InspectorTree
import autojs6.mobile.studio.core.inspector.InspectorTreeParser
import autojs6.mobile.studio.core.inspector.RemoteInspector
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.Block
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class InspectorUiState(
    val tree: InspectorTree = InspectorTree.EMPTY,
    val selected: Int? = null,
    val screenshotPath: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val source: InspectorSource = InspectorSource.MCP,
    val query: String = "",
    /** 远程设备上实际使用的控件树工具名（便于诊断）。 */
    val remoteTool: String? = null,
)

/** 界面检查器：远程 MCP 设备优先，本机无障碍作为后备。纯逻辑在 core/inspector。 */
class InspectorHolder(
    private val application: android.app.Application,
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val feedback: FeedbackHolder,
    private val projects: ProjectHolder,
    private val mcp: McpHolder,
) {
    private val _state = MutableStateFlow(InspectorUiState())
    val state: StateFlow<InspectorUiState> = _state.asStateFlow()
    private var job: Job? = null

    /** 远程控件树工具：按名称优先级匹配 AutoJs6 Bridge 常见命名。 */
    fun remoteDumpTool(tools: List<McpTool> = mcp.tools): McpTool? {
        RemoteInspector.pickDumpTool(tools.map { it.name })?.let { n -> tools.firstOrNull { it.name == n }?.let { return it } }
        val preferred = listOf("ui_dump", "dump_ui", "ui_tree", "layout_dump", "dump_layout", "ui_hierarchy", "get_ui_tree")
        preferred.forEach { name -> tools.firstOrNull { it.name.equals(name, true) }?.let { return it } }
        return tools.firstOrNull { t ->
            val n = t.name.lowercase()
            ("dump" in n || "hierarchy" in n || "tree" in n || "layout" in n) && ("ui" in n || "node" in n || "layout" in n)
        }
    }

    private fun remoteScreenshotTool(): McpTool? = RemoteInspector.pickScreenshotTool(mcp.tools.map { it.name })
        ?.let { n -> mcp.tools.firstOrNull { it.name == n } } ?: mcp.tools.firstOrNull { t ->
        val n = t.name.lowercase(); "screenshot" in n || "capture_screen" in n || n == "screen_capture"
    }

    fun refresh(source: InspectorSource) {
        job?.cancel()
        _state.update { it.copy(loading = true, error = null, source = source) }
        job = scope.launch {
            try {
                when (source) {
                    InspectorSource.MCP -> loadRemote()
                    InspectorSource.NATIVE -> loadNative()
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(loading = false) }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "读取控件树失败") }
            }
        }
    }

    private suspend fun loadRemote() {
        val tool = remoteDumpTool() ?: throw IllegalStateException(
            if (mcp.tools.isEmpty()) "MCP 设备未连接。" else "远程设备未提供控件树工具（ui_dump 等）。",
        )
        val raw = mcp.call(tool, RemoteInspector.dumpArgs(), "MCP Bridge 已断开。")
        val tree = InspectorTreeParser.parse(raw, InspectorSource.MCP)
        if (tree.nodes.isEmpty()) throw IllegalStateException("远程控件树为空或格式无法解析（工具 ${tool.name}）。")
        val shot = remoteScreenshotTool()?.let { t ->
            runCatching { pathOf(mcp.call(t, JsonObject(emptyMap()))) }.getOrNull()
        }
        _state.update { it.copy(tree = tree, selected = null, screenshotPath = shot, loading = false, remoteTool = tool.name) }
    }

    private suspend fun loadNative() {
        val args = buildJsonObject { put("tree", true); put("maxDepth", 20); put("maxNodes", 600) }
        val raw = container.nativeTools.execute("native_ui_dump", args)
        val tree = InspectorTreeParser.parse(raw, InspectorSource.NATIVE)
        val shot = runCatching { pathOf(container.nativeTools.execute("native_screen_capture", JsonObject(emptyMap()))) }.getOrNull()
        _state.update { it.copy(tree = tree, selected = null, screenshotPath = shot, loading = false, remoteTool = null) }
    }

    private fun pathOf(e: JsonElement): String? = runCatching {
        e.jsonObject["path"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    fun select(index: Int?) = _state.update { it.copy(selected = index) }
    fun query(q: String) = _state.update { it.copy(query = q) }

    fun appendBlocks(blocks: List<Block>) {
        if (blocks.isEmpty()) return
        val project = projects.current.project
        projects.commit(project.copy(root = project.root + blocks), application.getString(autojs6.mobile.studio.R.string.inspector_added, blocks.size))
    }

    /** 立即在目标设备执行点击（按 bounds 中心）。MCP 来源走远程 click 类工具，否则本机。 */
    fun runClick(node: InspectorNode) {
        val b = node.bounds
        if (!b.isValid) { feedback.error("节点没有有效 bounds。"); return }
        val x = (b.left + b.right) / 2
        val y = (b.top + b.bottom) / 2
        scope.launch {
            try {
                val remoteClick = if (_state.value.source == InspectorSource.MCP) {
                    mcp.tools.firstOrNull { it.name.equals("click", true) || it.name.equals("ui_click", true) || it.name.equals("tap", true) }
                } else null
                val args = buildJsonObject { put("x", JsonPrimitive(x)); put("y", JsonPrimitive(y)) }
                if (remoteClick != null) mcp.call(remoteClick, args) else container.nativeTools.execute("native_ui_click", args)
                feedback.notice("已点击 ($x, $y)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                feedback.report(e)
            }
        }
    }
}
