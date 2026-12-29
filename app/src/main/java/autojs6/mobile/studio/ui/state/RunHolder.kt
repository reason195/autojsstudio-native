package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.core.run.RunTools
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 最近一次“在设备上运行并回传日志”的结果。 */
data class RunUiState(
    val running: Boolean = false,
    val output: String? = null,
    val error: String? = null,
    val toolName: String? = null,
    val filename: String? = null,
    val savedOnly: Boolean = false,
    val at: Long? = null,
)

/**
 * 通过 MCP Bridge 的运行脚本工具在设备上执行当前生成代码并回传结果。
 * 没有可用工具时退化为保存到 SAF 工作区并给出提示，不会在应用内直接执行脚本。
 */
class RunHolder(
    private val scope: CoroutineScope,
    private val feedback: FeedbackHolder,
    private val projects: ProjectHolder,
    private val mcp: () -> McpHolder,
    private val device: DeviceHolder,
) {
    private val _state = MutableStateFlow(RunUiState())
    val state: StateFlow<RunUiState> = _state.asStateFlow()

    val availableToolName: String? get() = RunTools.pick(mcp().tools)?.name

    fun runScript() {
        if (_state.value.running) return
        val snapshot = projects.current
        val tool = RunTools.pick(mcp().tools)
        val filename = device.scriptFilename(snapshot.project)
        if (tool == null && device.state.value.safFolder == null) {
            _state.value = RunUiState(
                output = "没有发现可运行脚本的 MCP 工具，且尚未选择 SAF 工作区。\n脚本未执行：请连接提供脚本运行工具的 MCP Bridge，或先在“设备”页选择 SAF 目录（保存后到 AutoJs6 手动运行）。",
                filename = filename,
                savedOnly = true,
                at = System.currentTimeMillis(),
            )
            feedback.notice("脚本未执行：未发现 MCP 运行脚本工具")
            return
        }
        _state.value = RunUiState(running = true, toolName = tool?.name, filename = filename, savedOnly = tool == null)
        scope.launch {
            try {
                if (tool == null) {
                    val uri = device.saveScript().getOrThrow()
                    _state.value = RunUiState(
                        output = "没有发现可运行脚本的 MCP 工具，已把脚本保存到 SAF 工作区：\n$uri\n请在 AutoJs6 中手动运行该文件。",
                        filename = filename,
                        savedOnly = true,
                        at = System.currentTimeMillis(),
                    )
                } else {
                    feedback.busy("正在设备上运行脚本…")
                    val args = RunTools.buildArgs(tool, snapshot.code, filename)
                    val result = mcp().call(tool, args, "MCP 尚未连接，请先连接 Bridge 再运行。")
                    val text = result.toString().take(4000)
                    _state.value = RunUiState(
                        output = text.ifBlank { "工具 ${tool.name} 已返回空结果。" },
                        toolName = tool.name,
                        filename = filename,
                        at = System.currentTimeMillis(),
                    )
                    feedback.update { it.copy(busy = null, notice = "已在设备上调用 ${tool.name}") }
                }
            } catch (error: CancellationException) {
                feedback.busy(null)
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    running = false,
                    error = error.message ?: "运行失败",
                    at = System.currentTimeMillis(),
                )
                feedback.update { it.copy(busy = null, error = "运行失败：${error.message ?: "未知错误"}") }
            }
        }
    }

    fun clear() {
        if (!_state.value.running) _state.value = RunUiState()
    }
}
