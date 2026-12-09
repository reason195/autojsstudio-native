package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.ai.AgentEvent
import autojs6.mobile.studio.core.ai.AgentToolCallLog
import autojs6.mobile.studio.core.ai.AiServiceNotConfiguredException
import autojs6.mobile.studio.core.mcp.McpAgent
import autojs6.mobile.studio.ui.AgentUiMessage
import autojs6.mobile.studio.ui.AgentUiState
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

/** AI 设备助手：工具调用循环、消息与日志。单一运行中的 Job，可取消。 */
class AgentHolder(
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val feedback: FeedbackHolder,
    private val mcp: McpHolder,
) {
    private val _state = MutableStateFlow(AgentUiState(autoExecute = container.preferences.autoExecute))
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var sequence = 0L

    fun setPrompt(prompt: String) = _state.update { it.copy(prompt = prompt) }

    fun setAutoExecute(enabled: Boolean) {
        container.preferences.autoExecute = enabled
        _state.update { it.copy(autoExecute = enabled) }
    }

    fun clearLog() = _state.update { it.copy(messages = emptyList(), logs = emptyList()) }

    fun start() {
        if (_state.value.running || job?.isActive == true) return
        val prompt = _state.value.prompt.trim()
        if (prompt.isEmpty()) {
            feedback.error("请先描述要执行的设备任务。")
            return
        }
        val autoExecute = _state.value.autoExecute
        feedback.error(null)
        _state.update { it.copy(running = true) }
        append("user", prompt)

        job = scope.launch {
            try {
                val credentials = withContext(Dispatchers.IO) {
                    container.aiServiceRepository.defaultCredentials()
                } ?: throw AiServiceNotConfiguredException()
                val tools = if (autoExecute) container.nativeTools.tools() + mcp.tools else emptyList()
                val result = McpAgent(container.aiClient).run(
                    credentials = credentials,
                    prompt = prompt,
                    tools = tools,
                    callTool = { tool, args ->
                        if (tool.name.startsWith("native_")) {
                            container.nativeTools.execute(tool.name, args)
                        } else {
                            mcp.call(tool, args, "MCP Bridge 已断开。")
                        }
                    },
                    onEvent = { event -> handle(event) },
                )
                val lastAssistant = _state.value.messages.lastOrNull { it.role == "assistant" }
                if (lastAssistant?.content != result.finalText) append("assistant", result.finalText)
            } catch (error: CancellationException) {
                append("notice", "已停止 AI 工具执行。")
                throw error
            } catch (error: Exception) {
                feedback.error(error.message ?: "AI 设备助手执行失败")
            } finally {
                _state.update { it.copy(running = false) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.update { it.copy(running = false) }
    }

    private fun handle(event: AgentEvent) {
        when (event) {
            is AgentEvent.Assistant -> append("assistant", event.content)
            is AgentEvent.Notice -> append("notice", event.message)
            is AgentEvent.Failure -> feedback.error(event.message)
            is AgentEvent.Tool -> upsertLog(event.call)
        }
    }

    private fun append(role: String, content: String) {
        _state.update { it.copy(messages = it.messages + AgentUiMessage(++sequence, role, content)) }
    }

    private fun upsertLog(call: AgentToolCallLog) {
        _state.update { current ->
            val index = current.logs.indexOfFirst { it.id == call.id }
            val logs = if (index >= 0) current.logs.toMutableList().also { it[index] = call } else current.logs + call
            current.copy(logs = logs)
        }
    }
}
