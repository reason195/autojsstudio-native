package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.ai.AiClient
import autojs6.mobile.studio.core.ai.AiProviderKind
import autojs6.mobile.studio.core.ai.AiServiceIndex
import autojs6.mobile.studio.core.ai.AiServiceNotConfiguredException
import autojs6.mobile.studio.core.ai.AiValidationException
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.block.ProjectDiff
import autojs6.mobile.studio.core.dev.DevSeed
import autojs6.mobile.studio.core.model.DiagnosticSeverity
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

/** 上一次 AI 改写的积木级摘要，用于在界面展示变更详情。 */
data class AiRewriteInfo(
    val summary: String,
    val model: String,
    val diff: ProjectDiff.Summary,
    val focusLabel: String? = null,
    val fixedDiagnostics: Boolean = false,
)

data class AiUiState(
    val prompt: String = DEFAULT_PROMPT,
    val aiIndex: AiServiceIndex = AiServiceIndex(),
    val availableModels: List<String> = emptyList(),
    val lastRewrite: AiRewriteInfo? = null,
    val history: List<AiClient.RewriteTurn> = emptyList(),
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

    fun clearRewriteInfo() = _state.update { it.copy(lastRewrite = null) }

    fun rewrite() {
        val prompt = _state.value.prompt
        if (prompt.isBlank()) {
            feedback.error("请先描述要改写的流程。")
            return
        }
        launchRewrite(prompt = prompt, focusBlockId = projects.current.focusBlockId, fixedDiagnostics = false)
    }

    /** 把当前静态诊断整理成一次修复请求，交给 AI 直接改写。 */
    fun fixDiagnostics() {
        val diagnostics = projects.current.diagnostics
        if (diagnostics.isEmpty()) {
            feedback.notice("当前没有需要修复的诊断问题")
            return
        }
        val issueText = diagnostics.take(12).joinToString("\n") { item ->
            val severity = if (item.severity == DiagnosticSeverity.ERROR) "ERROR" else "WARN"
            val line = item.line?.let { " 第${it}行" }.orEmpty()
            val fix = item.fix?.takeIf { it.isNotBlank() }?.let { " 建议：$it" }.orEmpty()
            "- [$severity][${item.code}]$line ${item.message}$fix"
        }
        val prompt = "请修复下面这些静态诊断问题，尽量只改动相关积木并保持其它积木不变：\n$issueText"
            .take(1_200)
        launchRewrite(prompt = prompt, focusBlockId = null, fixedDiagnostics = true)
    }

    private fun launchRewrite(prompt: String, focusBlockId: String?, fixedDiagnostics: Boolean) {
        if (feedback.isBusy || rewriteJob?.isActive == true) return
        val original = projects.current.project
        val history = _state.value.history
        if (!fixedDiagnostics) container.preferences.lastPrompt = prompt
        rewriteJob = scope.launch {
            feedback.update { it.copy(busy = if (fixedDiagnostics) "AI 正在修复诊断…" else "AI 正在改写…", error = null, notice = null) }
            try {
                val credentials = withContext(Dispatchers.IO) {
                    container.aiServiceRepository.defaultCredentials()
                } ?: throw AiServiceNotConfiguredException()
                val outcome = container.aiClient.rewrite(
                    credentials = credentials,
                    prompt = prompt,
                    project = original,
                    focusBlockId = focusBlockId,
                    history = history,
                )
                val focusLabel = focusBlockId?.let { id ->
                    BlockTreeOps.findById(original, id)?.let { BlockTreeOps.describe(it.block).first }
                }
                val merged = if (focusBlockId != null) {
                    val originalRef = BlockTreeOps.findById(original, focusBlockId)
                        ?: throw AiValidationException("选中的积木已不存在，请重新选择后再改写。")
                    val aiRef = BlockTreeOps.findById(outcome.project, focusBlockId)
                        ?: throw AiValidationException("AI 输出没有保留被选中的积木（$focusBlockId），已拒绝替换以避免破坏其它积木。")
                    BlockTreeOps.replaceBlock(original, originalRef.path, originalRef.index, aiRef.block)
                } else {
                    outcome.project
                }.let { it.copy(id = original.id, name = original.name) }

                val diff = ProjectDiff.summarize(original, merged)
                projects.commit(merged, undoProject = original)
                val info = AiRewriteInfo(
                    summary = outcome.summary,
                    model = outcome.model,
                    diff = diff,
                    focusLabel = focusLabel,
                    fixedDiagnostics = fixedDiagnostics,
                )
                _state.update {
                    it.copy(
                        lastRewrite = info,
                        history = (history + AiClient.RewriteTurn(prompt.take(200), outcome.summary)).takeLast(4),
                    )
                }
                val scopeText = focusLabel?.let { label -> "（仅选中积木：$label）" }.orEmpty()
                feedback.update { it.copy(busy = null, notice = "AI 改写完成$scopeText：${outcome.summary}（${diff.text}）") }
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
