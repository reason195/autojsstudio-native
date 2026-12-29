package autojs6.mobile.studio.ui

import autojs6.mobile.studio.core.ai.AgentToolCallLog
import autojs6.mobile.studio.core.ai.AiServiceIndex
import autojs6.mobile.studio.core.mcp.DeviceSummary
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.mcp.ProtocolMode
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectLibraryState
import autojs6.mobile.studio.ui.state.AiRewriteInfo
import autojs6.mobile.studio.ui.state.RunUiState
import autojs6.mobile.studio.core.record.RecordResult

enum class StudioPanel { WRITE, BLOCKS, DIAGNOSE, DEVICE }

/** 设备页内部的子页签：本机/MCP 设备、界面检查器、AI 助手。 */
enum class DeviceSection { DEVICE, INSPECTOR, AGENT }

data class NativeStatus(
    val accessibility: Boolean = false,
    val projection: Boolean = false,
    val overlayPermission: Boolean = false,
    val overlayRunning: Boolean = false,
    val safFolder: String? = null,
)

data class McpUiState(
    val endpoint: String = "",
    val connected: Boolean = false,
    val mode: ProtocolMode? = null,
    val protocolVersion: String? = null,
    val tools: List<McpTool> = emptyList(),
    val notice: String? = null,
    val securityWarning: String? = null,
    val connecting: Boolean = false,
)

data class McpPresetUi(
    val name: String,
    val endpoint: String,
    val token: String,
)

data class AgentUiMessage(
    val id: Long,
    val role: String,
    val content: String,
)

data class AgentUiState(
    val running: Boolean = false,
    val autoExecute: Boolean = true,
    val prompt: String = "",
    val messages: List<AgentUiMessage> = emptyList(),
    val logs: List<AgentToolCallLog> = emptyList(),
)

data class StudioUiState(
    val library: ProjectLibraryState = ProjectLibraryOps.createInitial(),
    val project: Project = ProjectLibraryOps.activeProject(ProjectLibraryOps.createInitial()),
    val panel: StudioPanel = StudioPanel.WRITE,
    val prompt: String = "进入频道签到，识别倒计时并浏览 15 秒，然后关闭弹窗",
    val code: String = "",
    val lineBlocks: List<String?> = emptyList(),
    val diagnostics: List<Diagnostic> = emptyList(),
    val plugins: DevicePlugins = DevicePlugins(),
    val deviceSummary: DeviceSummary = DeviceSummary(),
    val mcp: McpUiState = McpUiState(),
    val agent: AgentUiState = AgentUiState(),
    val aiIndex: AiServiceIndex = AiServiceIndex(),
    val availableModels: List<String> = emptyList(),
    val busy: String? = null,
    val notice: String? = null,
    val error: String? = null,
    val undoProject: Project? = null,
    val native: NativeStatus = NativeStatus(),
    val hasBackup: Boolean = false,
    val devMcpPresets: List<McpPresetUi> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val copiedBlocks: List<Block> = emptyList(),
    val focusBlockId: String? = null,
    val lastRewrite: AiRewriteInfo? = null,
    val run: RunUiState = RunUiState(),
    val recording: Boolean = false,
    val recordedCount: Int = 0,
    val lastRecording: RecordResult? = null,
)
