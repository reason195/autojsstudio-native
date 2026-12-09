package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.mcp.DeviceInfoParser
import autojs6.mobile.studio.core.mcp.DeviceSummary
import autojs6.mobile.studio.core.mcp.McpClient
import autojs6.mobile.studio.core.mcp.McpEndpoint
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.mcp.ProtocolMode
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.ui.McpPresetUi
import autojs6.mobile.studio.ui.McpUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

data class McpFeatureState(
    val mcp: McpUiState = McpUiState(),
    val plugins: DevicePlugins = DevicePlugins(),
    val deviceSummary: DeviceSummary = DeviceSummary(),
    val devPresets: List<McpPresetUi> = emptyList(),
)

/** MCP Bridge 连接、会话（仅内存）、远程设备信息/插件。 */
class McpHolder(
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val feedback: FeedbackHolder,
    private val onPluginsChanged: (DevicePlugins) -> Unit,
) {
    private data class Session(
        val client: McpClient,
        val tools: List<McpTool>,
        val mode: ProtocolMode,
        val protocolVersion: String,
    )

    private val _state = MutableStateFlow(McpFeatureState())
    val state: StateFlow<McpFeatureState> = _state.asStateFlow()

    @Volatile private var session: Session? = null
    private var connectJob: Job? = null

    val plugins: DevicePlugins get() = _state.value.plugins
    val tools: List<McpTool> get() = session?.tools.orEmpty()

    fun setPresets(presets: List<McpPresetUi>) = _state.update { it.copy(devPresets = presets) }
    fun setEndpoint(endpoint: String) = _state.update { it.copy(mcp = it.mcp.copy(endpoint = endpoint)) }

    fun connect(rawEndpoint: String, token: String, allowInsecure: Boolean, silent: Boolean = false) {
        if (_state.value.mcp.connecting) return
        val endpoint = runCatching { McpEndpoint.normalize(rawEndpoint) }
            .getOrElse { feedback.report(it); return }
        val warning = McpEndpoint.securityWarning(endpoint, token)
        if (warning != null && token.isNotBlank() && !allowInsecure) {
            feedback.error("$warning 请勾选“允许 HTTP 明文”后重试。")
            _state.update { it.copy(mcp = it.mcp.copy(securityWarning = warning)) }
            return
        }
        _state.update {
            it.copy(mcp = it.mcp.copy(endpoint = endpoint, connecting = true, connected = false, securityWarning = warning))
        }
        feedback.update { it.copy(busy = "正在连接 MCP Bridge…", error = null) }
        connectJob = scope.launch {
            val client = McpClient(endpoint, token)
            try {
                val result = withContext(Dispatchers.IO) { client.listTools() }
                session?.client?.close()
                session = Session(client, result.tools, result.mode, result.protocolVersion)
                container.preferences.mcpEndpoint = endpoint
                _state.update {
                    it.copy(
                        mcp = it.mcp.copy(
                            connected = true, connecting = false,
                            mode = result.mode, protocolVersion = result.protocolVersion,
                            tools = result.tools,
                            notice = result.fallbackNotice ?: "已连接：发现 ${result.tools.size} 个工具",
                        ),
                    )
                }
                feedback.busy(null)
                refreshDeviceInfo(auto = true)
            } catch (error: CancellationException) {
                client.close()
                _state.update { it.copy(mcp = it.mcp.copy(connecting = false)) }
                feedback.busy(null)
                throw error
            } catch (error: Exception) {
                client.close()
                _state.update { it.copy(mcp = it.mcp.copy(connected = false, connecting = false, tools = emptyList())) }
                feedback.update { it.copy(busy = null, error = if (silent) null else error.message ?: "MCP 连接失败") }
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        connectJob = null
        session?.client?.close()
        session = null
        _state.update { it.copy(mcp = McpUiState(endpoint = it.mcp.endpoint)) }
        feedback.notice("已断开 MCP Bridge")
    }

    fun refreshTools() {
        val current = session ?: return
        scope.launch {
            feedback.busy("正在刷新工具…")
            try {
                val result = withContext(Dispatchers.IO) { current.client.listTools() }
                session = session?.copy(tools = result.tools, mode = result.mode, protocolVersion = result.protocolVersion)
                _state.update {
                    it.copy(
                        mcp = it.mcp.copy(
                            connected = true, tools = result.tools,
                            mode = result.mode, protocolVersion = result.protocolVersion,
                            notice = "已刷新：${result.tools.size} 个工具",
                        ),
                    )
                }
                feedback.busy(null)
                refreshDeviceInfo(auto = true)
            } catch (error: CancellationException) {
                feedback.busy(null)
                throw error
            } catch (error: Exception) {
                feedback.update { it.copy(busy = null, error = error.message ?: "刷新工具失败") }
            }
        }
    }

    fun refreshDeviceInfo(auto: Boolean = false) {
        val current = session ?: return
        val tool = current.tools.firstOrNull { it.name.equals("device_info", ignoreCase = true) }
            ?: current.tools.firstOrNull { it.name.contains("device_info", ignoreCase = true) }
            ?: return
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    current.client.callTool(tool, JsonObject(emptyMap()), current.mode, current.protocolVersion)
                }
                val plugins = DeviceInfoParser.parsePlugins(result)
                _state.update { it.copy(plugins = plugins, deviceSummary = DeviceInfoParser.parseSummary(result)) }
                onPluginsChanged(plugins)
                if (!auto) feedback.notice("已刷新设备信息与插件状态")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!auto) feedback.error("读取设备信息失败：${error.message}")
            }
        }
    }

    suspend fun call(tool: McpTool, args: JsonObject, disconnectedMessage: String = "MCP 尚未连接。"): JsonElement {
        val current = session ?: throw IllegalStateException(disconnectedMessage)
        return withContext(Dispatchers.IO) {
            current.client.callTool(tool, args, current.mode, current.protocolVersion)
        }
    }

    fun close() {
        session?.client?.close()
        session = null
    }
}
