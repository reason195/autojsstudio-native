package autojs6.mobile.studio.ui

import android.app.Application
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import autojs6.mobile.studio.StudioApplication
import autojs6.mobile.studio.core.ai.AgentEvent
import autojs6.mobile.studio.core.ai.AgentToolCallLog
import autojs6.mobile.studio.core.ai.AiProviderKind
import autojs6.mobile.studio.core.ai.AiServiceNotConfiguredException
import autojs6.mobile.studio.core.ai.AiServiceIndex
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.dev.DevAiProvider
import autojs6.mobile.studio.core.dev.DevSeed
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.mcp.DeviceInfoParser
import autojs6.mobile.studio.core.mcp.McpAgent
import autojs6.mobile.studio.core.mcp.McpClient
import autojs6.mobile.studio.core.mcp.McpEndpoint
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.mcp.ProtocolMode
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectLibraryState
import autojs6.mobile.studio.native.accessibility.StudioAccessibilityService
import autojs6.mobile.studio.native.capture.CaptureBridge
import autojs6.mobile.studio.native.overlay.OverlayService
import autojs6.mobile.studio.native.saf.SafEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as StudioApplication).container
    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<StudioUiState> = _state.asStateFlow()

    private data class McpSession(
        val client: McpClient,
        val tools: List<McpTool>,
        val mode: ProtocolMode,
        val protocolVersion: String,
        val endpoint: String,
    )

    private var mcpClient: McpClient? = null
    private var mcpSession: McpSession? = null
    private var mcpToken: String = ""
    private var agentJob: Job? = null
    private var messageSequence = 0L
    private val saveChannel = Channel<ProjectLibraryState>(Channel.CONFLATED)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (library in saveChannel) {
                val result = container.projectRepository.save(library)
                result.exceptionOrNull()?.let { error ->
                    _state.update { it.copy(error = "项目库保存失败：${error.message}") }
                }
            }
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { container.projectRepository.load() }
            _state.update { current ->
                val project = ProjectLibraryOps.activeProject(result.state)
                val code = CodeGen.generateCode(project)
                current.copy(
                    library = result.state,
                    project = project,
                    code = code,
                    diagnostics = Diagnose.diagnose(code, current.plugins),
                    error = result.error,
                    hasBackup = result.hasBackup,
                    aiIndex = container.aiServiceRepository.index(),
                    prompt = container.preferences.lastPrompt.ifBlank { current.prompt },
                    agent = current.agent.copy(autoExecute = container.preferences.autoExecute),
                )
            }
            if (result.error == null || result.restoredFromBackup) {
                withContext(Dispatchers.IO) { container.projectRepository.save(result.state) }
            }

            val seed = container.devSeed
            if (seed != null) {
                _state.update { current ->
                    current.copy(
                        devMcpPresets = seed.mcp.map { McpPresetUi(it.name, it.endpoint, it.token) },
                    )
                }
                seedAiProviders(seed)
                val preferred = seed.mcp.firstOrNull { it.default } ?: seed.mcp.firstOrNull()
                if (preferred != null) {
                    _state.update { it.copy(mcp = it.mcp.copy(endpoint = preferred.endpoint)) }
                    connectMcp(preferred.endpoint, preferred.token, allowInsecure = true, silent = true)
                }
            } else {
                val endpoint = container.preferences.mcpEndpoint
                if (endpoint.isNotBlank()) {
                    connectMcp(endpoint, "", allowInsecure = true, silent = true)
                }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                refreshNativeStatus()
                delay(1_500)
            }
        }
    }

    private suspend fun seedAiProviders(seed: DevSeed) {
        if (seed.ai.isEmpty()) return
        withContext(Dispatchers.IO) {
            seed.ai.forEach { provider ->
                val existing = container.aiServiceRepository.index().profiles
                    .firstOrNull { it.baseUrl == provider.baseUrl.trimEnd('/') }
                if (existing == null) {
                    runCatching {
                        container.aiServiceRepository.save(
                            existingId = null,
                            name = provider.name,
                            provider = if (provider.provider == "local-openai-compatible") {
                                AiProviderKind.LOCAL_OPENAI_COMPATIBLE
                            } else {
                                AiProviderKind.OPENAI_COMPATIBLE
                            },
                            baseUrl = provider.baseUrl,
                            model = provider.model,
                            apiKey = provider.apiKey,
                        )
                    }
                }
                if (provider.default) {
                    val id = container.aiServiceRepository.index().profiles
                        .firstOrNull { it.baseUrl == provider.baseUrl.trimEnd('/') }?.id
                    if (id != null) runCatching { container.aiServiceRepository.setDefault(id) }
                }
            }
        }
        _state.update { it.copy(aiIndex = container.aiServiceRepository.index()) }
    }

    fun connectDevPreset(preset: McpPresetUi) {
        _state.update { it.copy(mcp = it.mcp.copy(endpoint = preset.endpoint)) }
        connectMcp(preset.endpoint, preset.token, allowInsecure = true)
    }

    private fun initialState(): StudioUiState {
        val library = ProjectLibraryOps.createInitial()
        val project = ProjectLibraryOps.activeProject(library)
        val code = CodeGen.generateCode(project)
        return StudioUiState(
            library = library,
            project = project,
            code = code,
            diagnostics = Diagnose.diagnose(code, DevicePlugins()),
            prompt = "进入频道签到，识别倒计时并浏览 15 秒，然后关闭弹窗",
        )
    }

    fun setPanel(panel: StudioPanel) {
        _state.update { it.copy(panel = panel) }
    }

    fun setPrompt(prompt: String) {
        _state.update { it.copy(prompt = prompt) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun refreshNativeStatus() {
        val context = getApplication<Application>()
        val status = NativeStatus(
            accessibility = StudioAccessibilityService.isConnected(),
            projection = CaptureBridge.isActive(),
            overlayPermission = Settings.canDrawOverlays(context),
            overlayRunning = OverlayService.isRunning(),
            safFolder = container.safWorkspace.displayName(),
        )
        _state.update { if (it.native == status) it else it.copy(native = status) }
    }

    // ---------------------------------------------------------------- projects

    private fun applyLibrary(library: ProjectLibraryState, notice: String? = null) {
        val project = ProjectLibraryOps.activeProject(library)
        val code = CodeGen.generateCode(project)
        _state.update {
            it.copy(
                library = library,
                project = project,
                code = code,
                diagnostics = Diagnose.diagnose(code, it.plugins),
                undoProject = null,
                notice = notice,
            )
        }
        persist()
    }

    private fun commitProject(project: Project, notice: String? = null) {
        _state.update { current ->
            val library = ProjectLibraryOps.updateProject(current.library, project)
            val code = CodeGen.generateCode(project)
            current.copy(
                library = library,
                project = project,
                code = code,
                diagnostics = Diagnose.diagnose(code, current.plugins),
                notice = notice ?: current.notice,
            )
        }
        persist()
    }

    private fun persist() {
        saveChannel.trySend(_state.value.library)
    }

    fun newProject(kind: NewProjectKind, name: String? = null) {
        val (library, _) = ProjectLibraryOps.createProject(_state.value.library, kind, name)
        applyLibrary(library, "已创建新项目")
    }

    fun switchProject(projectId: String) {
        runCatching { ProjectLibraryOps.switchActive(_state.value.library, projectId) }
            .onSuccess { applyLibrary(it, "已切换项目") }
            .onFailure { reportError(it) }
    }

    fun renameProject(projectId: String, name: String) {
        runCatching { ProjectLibraryOps.rename(_state.value.library, projectId, name) }
            .onSuccess { applyLibrary(it, "项目已重命名") }
            .onFailure { reportError(it) }
    }

    fun duplicateProject(projectId: String) {
        runCatching { ProjectLibraryOps.duplicate(_state.value.library, projectId) }
            .onSuccess { (library, _) -> applyLibrary(library, "已复制项目") }
            .onFailure { reportError(it) }
    }

    fun deleteProject(projectId: String) {
        runCatching { ProjectLibraryOps.delete(_state.value.library, projectId) }
            .onSuccess { applyLibrary(it, "项目已删除") }
            .onFailure { reportError(it) }
    }

    fun restoreBackup() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { container.projectRepository.restoreBackup() }
            val project = ProjectLibraryOps.activeProject(result.state)
            val code = CodeGen.generateCode(project)
            _state.update {
                it.copy(
                    library = result.state,
                    project = project,
                    code = code,
                    diagnostics = Diagnose.diagnose(code, it.plugins),
                    error = result.error,
                    notice = if (result.error == null) "已从备份恢复项目库" else it.notice,
                    hasBackup = result.hasBackup,
                )
            }
        }
    }

    // ------------------------------------------------------------------ blocks

    fun addBlock(path: BlockPath, type: BlockType, atIndex: Int? = null) {
        runCatching { BlockTreeOps.addBlock(_state.value.project, path, type, atIndex) }
            .onSuccess { (project, _) -> commitProject(project, "已添加 ${type.wireName}") }
            .onFailure { reportError(it) }
    }

    fun duplicateBlock(path: BlockPath, index: Int) {
        runCatching { BlockTreeOps.duplicateBlock(_state.value.project, path, index) }
            .onSuccess { (project, _) -> commitProject(project, "已复制积木") }
            .onFailure { reportError(it) }
    }

    fun deleteBlock(path: BlockPath, index: Int) {
        runCatching { BlockTreeOps.deleteBlock(_state.value.project, path, index) }
            .onSuccess { commitProject(it, "已删除积木") }
            .onFailure { reportError(it) }
    }

    fun moveBlock(path: BlockPath, index: Int, delta: Int) {
        runCatching { BlockTreeOps.moveBlock(_state.value.project, path, index, delta) }
            .onSuccess { commitProject(it) }
            .onFailure { reportError(it) }
    }

    fun updateBlockParams(path: BlockPath, index: Int, params: Map<String, JsonElement>) {
        runCatching { BlockTreeOps.updateParams(_state.value.project, path, index, params) }
            .onSuccess { commitProject(it) }
            .onFailure { reportError(it) }
    }

    // ---------------------------------------------------------------------- AI

    fun rewriteWithAi() {
        val current = _state.value
        if (current.busy != null) return
        container.preferences.lastPrompt = current.prompt
        viewModelScope.launch {
            _state.update { it.copy(busy = "AI 正在改写…", error = null, notice = null) }
            try {
                val credentials = withContext(Dispatchers.IO) {
                    container.aiServiceRepository.defaultCredentials()
                } ?: throw AiServiceNotConfiguredException()
                val outcome = container.aiClient.rewrite(credentials, current.prompt, current.project)
                val merged = outcome.project.copy(id = current.project.id, name = current.project.name)
                _state.update {
                    val library = ProjectLibraryOps.updateProject(it.library, merged)
                    val code = CodeGen.generateCode(merged)
                    it.copy(
                        library = library,
                        project = merged,
                        code = code,
                        diagnostics = Diagnose.diagnose(code, it.plugins),
                        undoProject = it.project,
                        busy = null,
                        notice = "AI 改写完成：${outcome.summary}",
                    )
                }
                persist()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update {
                    it.copy(error = error.message ?: "AI 改写失败", busy = null)
                }
            }
        }
    }

    fun undoAiRewrite() {
        val previous = _state.value.undoProject ?: return
        _state.update { it.copy(undoProject = null, notice = "已恢复改写前的项目") }
        commitProject(previous, "已恢复改写前的项目")
    }

    fun dismissUndo() {
        _state.update { it.copy(undoProject = null) }
    }

    fun saveAiProfile(
        existingId: String?,
        name: String,
        provider: AiProviderKind,
        baseUrl: String,
        model: String,
        apiKey: String,
        clearStoredKey: Boolean,
    ): Result<AiServiceIndex> = runCatching {
        val index = container.aiServiceRepository.save(
            existingId, name, provider, baseUrl, model, apiKey, clearStoredKey,
        )
        refreshAiIndex(index)
        index
    }.onFailure { reportError(it) }

    fun setDefaultAiProfile(profileId: String) {
        runCatching { container.aiServiceRepository.setDefault(profileId) }
            .onSuccess {
                refreshAiIndex(it)
                _state.update { state -> state.copy(notice = "已设为默认 AI 服务") }
            }
            .onFailure { reportError(it) }
    }

    fun deleteAiProfile(profileId: String) {
        runCatching { container.aiServiceRepository.delete(profileId) }
            .onSuccess {
                refreshAiIndex(it)
                _state.update { state -> state.copy(notice = "AI 服务已删除") }
            }
            .onFailure { reportError(it) }
    }

    private fun refreshAiIndex(index: AiServiceIndex = container.aiServiceRepository.index()) {
        _state.update { it.copy(aiIndex = index) }
    }

    suspend fun fetchModels(profileId: String): Result<List<String>> = runCatching {
        val credentials = container.aiServiceRepository.credentials(profileId)
            ?: throw IllegalStateException("找不到 AI 服务配置。")
        val models = withContext(Dispatchers.IO) { container.aiClient.listModels(credentials) }
        _state.update { it.copy(availableModels = models) }
        models
    }.onFailure { reportError(it) }

    // --------------------------------------------------------------------- MCP

    fun connectMcp(
        rawEndpoint: String,
        token: String,
        allowInsecure: Boolean,
        silent: Boolean = false,
    ) {
        if (_state.value.mcp.connecting) return
        val endpoint = runCatching { McpEndpoint.normalize(rawEndpoint) }
            .getOrElse {
                reportError(it)
                return
            }
        val warning = McpEndpoint.securityWarning(endpoint, token)
        if (warning != null && token.isNotBlank() && !allowInsecure) {
            _state.update {
                it.copy(error = "$warning 请勾选“允许 HTTP 明文”后重试。", mcp = it.mcp.copy(securityWarning = warning))
            }
            return
        }

        mcpToken = token
        viewModelScope.launch {
            _state.update {
                it.copy(
                    busy = "正在连接 MCP Bridge…",
                    error = null,
                    mcp = it.mcp.copy(
                        endpoint = endpoint,
                        connecting = true,
                        connected = false,
                        securityWarning = warning,
                    ),
                )
            }
            val client = McpClient(endpoint, token)
            try {
                val result = withContext(Dispatchers.IO) { client.listTools() }
                mcpClient?.close()
                mcpClient = client
                mcpSession = McpSession(client, result.tools, result.mode, result.protocolVersion, endpoint)
                container.preferences.mcpEndpoint = endpoint
                _state.update {
                    it.copy(
                        busy = null,
                        mcp = it.mcp.copy(
                            connected = true,
                            connecting = false,
                            mode = result.mode,
                            protocolVersion = result.protocolVersion,
                            tools = result.tools,
                            notice = result.fallbackNotice ?: "已连接：发现 ${result.tools.size} 个工具",
                        ),
                    )
                }
                refreshDeviceInfo(auto = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                client.close()
                _state.update {
                    it.copy(
                        busy = null,
                        error = if (silent) null else error.message ?: "MCP 连接失败",
                        mcp = it.mcp.copy(connected = false, connecting = false, tools = emptyList()),
                    )
                }
            }
        }
    }

    fun disconnectMcp() {
        mcpClient?.close()
        mcpClient = null
        mcpSession = null
        mcpToken = ""
        _state.update {
            it.copy(
                mcp = McpUiState(endpoint = it.mcp.endpoint),
                notice = "已断开 MCP Bridge",
            )
        }
    }

    fun refreshTools() {
        val client = mcpClient ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "正在刷新工具…") }
            try {
                val result = withContext(Dispatchers.IO) { client.listTools() }
                mcpSession = mcpSession?.copy(
                    tools = result.tools,
                    mode = result.mode,
                    protocolVersion = result.protocolVersion,
                )
                _state.update {
                    it.copy(
                        busy = null,
                        mcp = it.mcp.copy(
                            connected = true,
                            tools = result.tools,
                            mode = result.mode,
                            protocolVersion = result.protocolVersion,
                            notice = "已刷新：${result.tools.size} 个工具",
                        ),
                    )
                }
                refreshDeviceInfo(auto = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(busy = null, error = error.message ?: "刷新工具失败") }
            }
        }
    }

    fun refreshDeviceInfo(auto: Boolean = false) {
        val session = mcpSession ?: return
        val tool = session.tools.firstOrNull { it.name.equals("device_info", ignoreCase = true) }
            ?: session.tools.firstOrNull { it.name.contains("device_info", ignoreCase = true) }
            ?: return
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    session.client.callTool(
                        tool,
                        JsonObject(emptyMap()),
                        session.mode,
                        session.protocolVersion,
                    )
                }
                applyDeviceResult(result)
                if (!auto) _state.update { it.copy(notice = "已刷新设备信息与插件状态") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!auto) {
                    _state.update { it.copy(error = "读取设备信息失败：${error.message}") }
                }
            }
        }
    }

    private fun applyDeviceResult(result: JsonElement) {
        val plugins = DeviceInfoParser.parsePlugins(result)
        val summary = DeviceInfoParser.parseSummary(result)
        _state.update {
            it.copy(
                plugins = plugins,
                deviceSummary = summary,
                diagnostics = Diagnose.diagnose(it.code, plugins),
            )
        }
    }

    suspend fun callTool(tool: McpTool, args: JsonObject): JsonElement {
        val session = mcpSession ?: throw IllegalStateException("MCP 尚未连接。")
        return withContext(Dispatchers.IO) {
            session.client.callTool(tool, args, session.mode, session.protocolVersion)
        }
    }

    suspend fun callNativeTool(name: String, args: JsonObject): JsonElement =
        container.nativeTools.execute(name, args)

    fun nativeToolList(): List<McpTool> = container.nativeTools.tools()

    suspend fun invokeTool(tool: McpTool, args: JsonObject): JsonElement =
        if (tool.name.startsWith("native_")) {
            container.nativeTools.execute(tool.name, args)
        } else {
            callTool(tool, args)
        }

    suspend fun nativeTools(): List<McpTool> = container.nativeTools.tools()

    // ------------------------------------------------------------------- agent

    fun setAgentPrompt(prompt: String) {
        _state.update { it.copy(agent = it.agent.copy(prompt = prompt)) }
    }

    fun setAutoExecute(enabled: Boolean) {
        container.preferences.autoExecute = enabled
        _state.update { it.copy(agent = it.agent.copy(autoExecute = enabled)) }
    }

    fun clearAgentLog() {
        _state.update { it.copy(agent = it.agent.copy(messages = emptyList(), logs = emptyList())) }
    }

    fun startAgent() {
        if (_state.value.agent.running) return
        val current = _state.value
        val prompt = current.agent.prompt.trim()
        if (prompt.isEmpty()) {
            reportError(IllegalArgumentException("请先描述要执行的设备任务。"))
            return
        }
        val autoExecute = current.agent.autoExecute
        _state.update {
            it.copy(
                error = null,
                agent = it.agent.copy(
                    running = true,
                    messages = it.agent.messages + AgentUiMessage(++messageSequence, "user", prompt),
                ),
            )
        }

        agentJob = viewModelScope.launch {
            try {
                val credentials = withContext(Dispatchers.IO) {
                    container.aiServiceRepository.defaultCredentials()
                } ?: throw AiServiceNotConfiguredException()
                val tools = if (autoExecute) {
                    container.nativeTools.tools() + mcpSession?.tools.orEmpty()
                } else {
                    emptyList()
                }

                val result = McpAgent(container.aiClient).run(
                    credentials = credentials,
                    prompt = prompt,
                    tools = tools,
                    callTool = { tool, args ->
                        if (tool.name.startsWith("native_")) {
                            container.nativeTools.execute(tool.name, args)
                        } else {
                            val session = mcpSession
                                ?: throw IllegalStateException("MCP Bridge 已断开。")
                            withContext(Dispatchers.IO) {
                                session.client.callTool(tool, args, session.mode, session.protocolVersion)
                            }
                        }
                    },
                    onEvent = { event -> handleAgentEvent(event) },
                )

                val lastAssistant = _state.value.agent.messages.lastOrNull { it.role == "assistant" }
                if (lastAssistant?.content != result.finalText) {
                    appendAgentMessage("assistant", result.finalText)
                }
            } catch (error: CancellationException) {
                appendAgentMessage("notice", "已停止 AI 工具执行。")
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "AI 设备助手执行失败") }
            } finally {
                _state.update { it.copy(agent = it.agent.copy(running = false)) }
            }
        }
    }

    private fun handleAgentEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.Assistant -> appendAgentMessage("assistant", event.content)
            is AgentEvent.Notice -> appendAgentMessage("notice", event.message)
            is AgentEvent.Failure -> _state.update { it.copy(error = event.message) }
            is AgentEvent.Tool -> updateAgentLog(event.call)
        }
    }

    private fun appendAgentMessage(role: String, content: String) {
        _state.update {
            it.copy(
                agent = it.agent.copy(
                    messages = it.agent.messages + AgentUiMessage(++messageSequence, role, content),
                ),
            )
        }
    }

    private fun updateAgentLog(call: AgentToolCallLog) {
        _state.update { current ->
            val logs = current.agent.logs.toMutableList()
            val index = logs.indexOfFirst { it.id == call.id }
            if (index >= 0) {
                logs[index] = call
            } else {
                logs += call
            }
            current.copy(agent = current.agent.copy(logs = logs))
        }
    }

    fun stopAgent() {
        agentJob?.cancel()
        agentJob = null
        _state.update { it.copy(agent = it.agent.copy(running = false)) }
    }

    // --------------------------------------------------------------------- SAF

    fun attachSaf(uri: Uri) {
        runCatching { container.safWorkspace.attach(uri) }
            .onSuccess { attached ->
                refreshNativeStatus()
                _state.update {
                    it.copy(
                        notice = if (attached) {
                            "已授权工作区：${container.safWorkspace.displayName() ?: uri}"
                        } else {
                            "未能持久化该目录授权，请重新选择。"
                        },
                    )
                }
            }
            .onFailure { reportError(it) }
    }

    fun detachSaf() {
        container.safWorkspace.detach()
        refreshNativeStatus()
        _state.update { it.copy(notice = "已取消 SAF 工作区授权") }
    }

    suspend fun safFiles(): Result<List<SafEntry>> = runCatching {
        withContext(Dispatchers.IO) { container.safWorkspace.list() }
    }

    suspend fun saveScriptToSaf(): Result<String> = runCatching {
        val project = _state.value.project
        val filename = scriptFilename(project)
        val uri = withContext(Dispatchers.IO) {
            container.safWorkspace.write(filename, _state.value.code)
        }
        _state.update { it.copy(notice = "已保存 $filename 到 SAF 工作区") }
        uri
    }

    fun scriptFilename(project: Project = _state.value.project): String {
        val base = project.name
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "-")
            .trim('-')
            .take(48)
            .ifEmpty { "autojs6-script" }
        return "$base.js"
    }

    suspend fun exportProjectJsonToSaf(): Result<String> = runCatching {
        val library = _state.value.library
        val payload = withContext(Dispatchers.IO) {
            container.projectRepository.exportProjectJson(library)
        }
        val name = "autojsstudio-projects.json"
        val uri = withContext(Dispatchers.IO) { container.safWorkspace.write(name, payload) }
        _state.update { it.copy(notice = "已导出项目库 JSON") }
        uri
    }

    // ------------------------------------------------------------------ native

    fun startOverlay() {
        OverlayService.start(getApplication())
        refreshNativeStatus()
        _state.update { it.copy(notice = "悬浮控制台已启动，点击悬浮球可拾色/框选") }
    }

    fun stopOverlay() {
        OverlayService.stop(getApplication())
        refreshNativeStatus()
    }

    fun stopCapture() {
        autojs6.mobile.studio.native.capture.ScreenCaptureService.stop(getApplication())
        refreshNativeStatus()
    }

    fun onProjectionStarted() {
        refreshNativeStatus()
        _state.update { it.copy(notice = "屏幕捕获已开始；可在悬浮球中使用取色/框选") }
    }

    fun reportError(error: Throwable) {
        _state.update { it.copy(error = error.message ?: "操作失败") }
    }
}
