package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.ai.AiProviderKind
import autojs6.mobile.studio.core.ai.AiServiceIndex
import autojs6.mobile.studio.core.ai.AiServiceNotConfiguredException
import autojs6.mobile.studio.core.dev.DevSeed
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

data class AiUiState(
    val prompt: String = DEFAULT_PROMPT,
    val aiIndex: AiServiceIndex = AiServiceIndex(),
    val availableModels: List<String> = emptyList(),
) {
    companion object {
        const val DEFAULT_PROMPT = "进入频道签到，识别倒计时并浏览 15 秒，然后关闭弹窗"
    }
}

/** BYOK 服务配置 + AI 改写草稿。 */
class AiHolder(
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val feedback: FeedbackHolder,
    private val projects: ProjectHolder,
) {
    private val _state = MutableStateFlow(AiUiState())
    val state: StateFlow<AiUiState> = _state.asStateFlow()
    private var rewriteJob: Job? = null

    fun loadPersisted() {
        _state.update {
            it.copy(
                aiIndex = container.aiServiceRepository.index(),
                prompt = container.preferences.lastPrompt.ifBlank { it.prompt },
            )
        }
    }

    fun setPrompt(prompt: String) = _state.update { it.copy(prompt = prompt) }

    fun rewrite() {
        if (feedback.isBusy || rewriteJob?.isActive == true) return
        val prompt = _state.value.prompt
        val original = projects.current.project
        container.preferences.lastPrompt = prompt
        rewriteJob = scope.launch {
            feedback.update { it.copy(busy = "AI 正在改写…", error = null, notice = null) }
            try {
                val credentials = withContext(Dispatchers.IO) {
                    container.aiServiceRepository.defaultCredentials()
                } ?: throw AiServiceNotConfiguredException()
                val outcome = container.aiClient.rewrite(credentials, prompt, original)
                val merged = outcome.project.copy(id = original.id, name = original.name)
                projects.commit(merged, undoProject = projects.current.project)
                feedback.update { it.copy(busy = null, notice = "AI 改写完成：${outcome.summary}") }
            } catch (error: CancellationException) {
                feedback.busy(null)
                throw error
            } catch (error: Exception) {
                feedback.update { it.copy(error = error.message ?: "AI 改写失败", busy = null) }
            }
        }
    }

    fun saveProfile(
        existingId: String?, name: String, provider: AiProviderKind,
        baseUrl: String, model: String, apiKey: String, clearStoredKey: Boolean,
    ): Result<AiServiceIndex> = runCatching {
        container.aiServiceRepository.save(existingId, name, provider, baseUrl, model, apiKey, clearStoredKey)
            .also(::setIndex)
    }.onFailure(feedback::report)

    fun setDefault(id: String) {
        runCatching { container.aiServiceRepository.setDefault(id) }
            .onSuccess { setIndex(it); feedback.notice("已设为默认 AI 服务") }
            .onFailure(feedback::report)
    }

    fun delete(id: String) {
        runCatching { container.aiServiceRepository.delete(id) }
            .onSuccess { setIndex(it); feedback.notice("AI 服务已删除") }
            .onFailure(feedback::report)
    }

    suspend fun fetchModels(id: String): Result<List<String>> = runCatching {
        val credentials = container.aiServiceRepository.credentials(id)
            ?: throw IllegalStateException("找不到 AI 服务配置。")
        val models = withContext(Dispatchers.IO) { container.aiClient.listModels(credentials) }
        _state.update { it.copy(availableModels = models) }
        models
    }.onFailure { if (it !is CancellationException) feedback.report(it) }

    private fun setIndex(index: AiServiceIndex) = _state.update { it.copy(aiIndex = index) }

    suspend fun seed(seed: DevSeed) {
        if (seed.ai.isEmpty()) return
        withContext(Dispatchers.IO) {
            val repo = container.aiServiceRepository
            seed.ai.forEach { provider ->
                val base = provider.baseUrl.trimEnd('/')
                if (repo.index().profiles.none { it.baseUrl == base }) {
                    runCatching {
                        repo.save(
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
                    repo.index().profiles.firstOrNull { it.baseUrl == base }?.id
                        ?.let { id -> runCatching { repo.setDefault(id) } }
                }
            }
        }
        setIndex(container.aiServiceRepository.index())
    }
}
