package autojs6.mobile.studio.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import autojs6.mobile.studio.StudioApplication
import autojs6.mobile.studio.core.ai.AiProviderKind
import autojs6.mobile.studio.core.ai.AiServiceIndex
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.native.saf.SafEntry
import autojs6.mobile.studio.ui.state.AgentHolder
import autojs6.mobile.studio.ui.state.AiHolder
import autojs6.mobile.studio.ui.state.DeviceHolder
import autojs6.mobile.studio.ui.state.FeedbackHolder
import autojs6.mobile.studio.ui.state.InspectorHolder
import autojs6.mobile.studio.core.inspector.InspectorNode
import autojs6.mobile.studio.core.inspector.InspectorSource
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.ui.state.McpHolder
import autojs6.mobile.studio.ui.state.ProjectHolder
import autojs6.mobile.studio.ui.state.StudioEffect
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 根 ViewModel：组合各功能持有者（ui.state 包）并对外暴露单一不可变 [StudioUiState]。
 * 公开方法签名与拆分前保持一致，screens/dialogs 无需修改；新代码可直接使用
 * [projects] / [ai] / [mcp] / [agent] / [device] 的细粒度 StateFlow。
 */
class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as StudioApplication).container
    private val scope = viewModelScope

    val feedback = FeedbackHolder()
    private lateinit var mcpRef: McpHolder
    val projects = ProjectHolder(scope, container, feedback) { mcpRef.plugins }
    val mcp = McpHolder(scope, container, feedback, onPluginsChanged = projects::recomputeDiagnostics)
        .also { mcpRef = it }
    val ai = AiHolder(scope, container, feedback, projects)
    val agent = AgentHolder(scope, container, feedback, mcp)
    val device = DeviceHolder(scope, application, container, feedback, projects)
    val inspector = InspectorHolder(application, scope, container, feedback, projects, mcp)

    private val panel = MutableStateFlow(StudioPanel.WRITE)

    private val _effects = Channel<StudioEffect>(Channel.BUFFERED)
    /** 一次性副作用（系统授权/选择器），由 Activity 收集。 */
    val effects: Flow<StudioEffect> = _effects.receiveAsFlow()

    val state: StateFlow<StudioUiState> = combine(
        projects.state, ai.state, mcp.state, agent.state, device.state, feedback.state, panel,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val p = values[0] as autojs6.mobile.studio.ui.state.ProjectUiState
        val a = values[1] as autojs6.mobile.studio.ui.state.AiUiState
        val m = values[2] as autojs6.mobile.studio.ui.state.McpFeatureState
        val g = values[3] as AgentUiState
        val d = values[4] as NativeStatus
        val f = values[5] as autojs6.mobile.studio.ui.state.FeedbackState
        StudioUiState(
            library = p.library,
            project = p.project,
            panel = values[6] as StudioPanel,
            prompt = a.prompt,
            code = p.code,
            diagnostics = p.diagnostics,
            plugins = m.plugins,
            deviceSummary = m.deviceSummary,
            mcp = m.mcp,
            agent = g,
            aiIndex = a.aiIndex,
            availableModels = a.availableModels,
            busy = f.busy,
            notice = f.notice,
            error = f.error,
            undoProject = p.undoProject,
            native = d,
            hasBackup = p.hasBackup,
            devMcpPresets = m.devPresets,
        )
    }.stateIn(scope, SharingStarted.Eagerly, StudioUiState(
        library = projects.current.library,
        project = projects.current.project,
        code = projects.current.code,
        diagnostics = projects.current.diagnostics,
    ))

    init {
        scope.launch {
            projects.load()
            ai.loadPersisted()
            val seed = container.devSeed
            if (seed != null) {
                mcp.setPresets(seed.mcp.map { McpPresetUi(it.name, it.endpoint, it.token) })
                ai.seed(seed)
                val preferred = seed.mcp.firstOrNull { it.default } ?: seed.mcp.firstOrNull()
                if (preferred != null) {
                    mcp.setEndpoint(preferred.endpoint)
                    mcp.connect(preferred.endpoint, preferred.token, allowInsecure = true, silent = true)
                }
            } else {
                val endpoint = container.preferences.mcpEndpoint
                if (endpoint.isNotBlank()) mcp.connect(endpoint, "", allowInsecure = true, silent = true)
            }
        }
        device.startPolling()
    }

    override fun onCleared() {
        agent.stop()
        mcp.close()
        _effects.close()
    }

    // ------------------------------------------------------------- shell
    fun setPanel(panel: StudioPanel) { this.panel.value = panel }
    fun setPrompt(prompt: String) = ai.setPrompt(prompt)
    fun clearError() = feedback.error(null)
    fun clearNotice() = feedback.notice(null)
    fun reportError(error: Throwable) = feedback.report(error)
    fun sendEffect(effect: StudioEffect) { _effects.trySend(effect) }

    // ---------------------------------------------------------- projects
    fun newProject(kind: NewProjectKind, name: String? = null) = projects.newProject(kind, name)
    fun switchProject(projectId: String) = projects.switch(projectId)
    fun renameProject(projectId: String, name: String) = projects.rename(projectId, name)
    fun duplicateProject(projectId: String) = projects.duplicate(projectId)
    fun deleteProject(projectId: String) = projects.delete(projectId)
    fun restoreBackup() = projects.restoreBackup()

    // ------------------------------------------------------------ blocks
    fun addBlock(path: BlockPath, type: BlockType, atIndex: Int? = null) = projects.addBlock(path, type, atIndex)
    fun duplicateBlock(path: BlockPath, index: Int) = projects.duplicateBlock(path, index)
    fun deleteBlock(path: BlockPath, index: Int) = projects.deleteBlock(path, index)
    fun moveBlock(path: BlockPath, index: Int, delta: Int) = projects.moveBlock(path, index, delta)
    fun updateBlockParams(path: BlockPath, index: Int, params: Map<String, JsonElement>) =
        projects.updateBlockParams(path, index, params)

    // ---------------------------------------------------------------- AI
    fun rewriteWithAi() = ai.rewrite()
    fun undoAiRewrite() = projects.undo()
    fun dismissUndo() = projects.dismissUndo()
    fun saveAiProfile(
        existingId: String?, name: String, provider: AiProviderKind,
        baseUrl: String, model: String, apiKey: String, clearStoredKey: Boolean,
    ): Result<AiServiceIndex> = ai.saveProfile(existingId, name, provider, baseUrl, model, apiKey, clearStoredKey)
    fun setDefaultAiProfile(profileId: String) = ai.setDefault(profileId)
    fun deleteAiProfile(profileId: String) = ai.delete(profileId)
    suspend fun fetchModels(profileId: String): Result<List<String>> = ai.fetchModels(profileId)

    // --------------------------------------------------------------- MCP
    fun connectMcp(rawEndpoint: String, token: String, allowInsecure: Boolean, silent: Boolean = false) =
        mcp.connect(rawEndpoint, token, allowInsecure, silent)
    fun connectDevPreset(preset: McpPresetUi) {
        mcp.setEndpoint(preset.endpoint)
        mcp.connect(preset.endpoint, preset.token, allowInsecure = true)
    }
    fun disconnectMcp() = mcp.disconnect()
    fun refreshTools() = mcp.refreshTools()
    fun refreshDeviceInfo(auto: Boolean = false) = mcp.refreshDeviceInfo(auto)
    suspend fun callTool(tool: McpTool, args: JsonObject): JsonElement = mcp.call(tool, args)
    suspend fun callNativeTool(name: String, args: JsonObject): JsonElement = device.executeNative(name, args)
    fun nativeToolList(): List<McpTool> = device.nativeTools()
    suspend fun nativeTools(): List<McpTool> = device.nativeTools()
    suspend fun invokeTool(tool: McpTool, args: JsonObject): JsonElement =
        if (tool.name.startsWith("native_")) device.executeNative(tool.name, args) else mcp.call(tool, args)

    // ------------------------------------------------------------- agent
    fun setAgentPrompt(prompt: String) = agent.setPrompt(prompt)
    fun setAutoExecute(enabled: Boolean) = agent.setAutoExecute(enabled)
    fun clearAgentLog() = agent.clearLog()
    fun startAgent() = agent.start()
    fun stopAgent() = agent.stop()

    // ---------------------------------------------------- device / SAF
    fun refreshNativeStatus() = device.refresh()
    fun attachSaf(uri: Uri) = device.attachSaf(uri)
    fun detachSaf() = device.detachSaf()
    suspend fun safFiles(): Result<List<SafEntry>> = device.safFiles()
    suspend fun saveScriptToSaf(): Result<String> = device.saveScript()
    fun scriptFilename(project: Project = projects.current.project): String = device.scriptFilename(project)
    suspend fun exportProjectJsonToSaf(): Result<String> = device.exportLibrary()
    fun startOverlay() = device.startOverlay()
    fun stopOverlay() = device.stopOverlay()
    fun stopCapture() = device.stopCapture()
    fun onProjectionStarted() = device.onProjectionStarted()

    // --------------------------------------------------------- inspector
    fun inspectorRefresh(source: InspectorSource) = inspector.refresh(source)
    fun inspectorSelect(index: Int?) = inspector.select(index)
    fun inspectorQuery(q: String) = inspector.query(q)
    fun inspectorAppendBlocks(blocks: List<Block>) = inspector.appendBlocks(blocks)
    fun inspectorRunClick(node: InspectorNode) = inspector.runClick(node)
}
