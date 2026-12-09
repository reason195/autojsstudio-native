package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectLibraryState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement

/** 项目库 + 积木编辑 + 派生的代码/诊断。 */
data class ProjectUiState(
    val library: ProjectLibraryState,
    val project: Project,
    val code: String,
    val diagnostics: List<Diagnostic>,
    val undoProject: Project? = null,
    val hasBackup: Boolean = false,
)

class ProjectHolder(
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val feedback: FeedbackHolder,
    private val plugins: () -> DevicePlugins,
) {
    private val _state = MutableStateFlow(derive(ProjectLibraryOps.createInitial(), DevicePlugins()))
    val state: StateFlow<ProjectUiState> = _state.asStateFlow()

    val current: ProjectUiState get() = _state.value

    /** CONFLATED：连续编辑只落盘最后一个快照，保存在 IO 上串行执行。 */
    private val saveChannel = Channel<ProjectLibraryState>(Channel.CONFLATED)

    init {
        scope.launch(Dispatchers.IO) {
            for (library in saveChannel) {
                container.projectRepository.save(library).exceptionOrNull()?.let { error ->
                    feedback.error("项目库保存失败：${error.message}")
                }
            }
        }
    }

    private fun derive(
        library: ProjectLibraryState,
        plugins: DevicePlugins,
        project: Project = ProjectLibraryOps.activeProject(library),
    ): ProjectUiState {
        val code = CodeGen.generateCode(project)
        return ProjectUiState(library, project, code, Diagnose.diagnose(code, plugins))
    }

    suspend fun load() {
        val result = withContext(Dispatchers.IO) { container.projectRepository.load() }
        _state.value = derive(result.state, plugins()).copy(hasBackup = result.hasBackup)
        feedback.error(result.error)
        if (result.error == null || result.restoredFromBackup) {
            withContext(Dispatchers.IO) { container.projectRepository.save(result.state) }
        }
    }

    fun recomputeDiagnostics(plugins: DevicePlugins) {
        _state.update { it.copy(diagnostics = Diagnose.diagnose(it.code, plugins)) }
    }

    private fun persist() {
        saveChannel.trySend(_state.value.library)
    }

    private fun applyLibrary(library: ProjectLibraryState, notice: String?) {
        _state.update { derive(library, plugins()).copy(hasBackup = it.hasBackup, undoProject = null) }
        feedback.notice(notice)
        persist()
    }

    /** 提交单个项目修改；notice 为 null 时保留现有通知（与旧行为一致）。 */
    fun commit(project: Project, notice: String? = null, undoProject: Project? = current.undoProject) {
        _state.update {
            val library = ProjectLibraryOps.updateProject(it.library, project)
            derive(library, plugins(), project).copy(hasBackup = it.hasBackup, undoProject = undoProject)
        }
        if (notice != null) feedback.notice(notice)
        persist()
    }

    private inline fun <T> attempt(block: () -> T, onSuccess: (T) -> Unit) {
        runCatching(block).onSuccess(onSuccess).onFailure(feedback::report)
    }

    // --- library
    fun newProject(kind: NewProjectKind, name: String?) {
        val (library, _) = ProjectLibraryOps.createProject(current.library, kind, name)
        applyLibrary(library, "已创建新项目")
    }

    fun switch(id: String) = attempt({ ProjectLibraryOps.switchActive(current.library, id) }) { applyLibrary(it, "已切换项目") }
    fun rename(id: String, name: String) = attempt({ ProjectLibraryOps.rename(current.library, id, name) }) { applyLibrary(it, "项目已重命名") }
    fun duplicate(id: String) = attempt({ ProjectLibraryOps.duplicate(current.library, id) }) { applyLibrary(it.first, "已复制项目") }
    fun delete(id: String) = attempt({ ProjectLibraryOps.delete(current.library, id) }) { applyLibrary(it, "项目已删除") }

    fun restoreBackup() {
        scope.launch {
            val result = withContext(Dispatchers.IO) { container.projectRepository.restoreBackup() }
            _state.value = derive(result.state, plugins()).copy(hasBackup = result.hasBackup)
            feedback.update {
                it.copy(
                    error = result.error,
                    notice = if (result.error == null) "已从备份恢复项目库" else it.notice,
                )
            }
        }
    }

    // --- blocks
    fun addBlock(path: BlockPath, type: BlockType, atIndex: Int?) =
        attempt({ BlockTreeOps.addBlock(current.project, path, type, atIndex) }) { commit(it.first, "已添加 ${type.wireName}") }

    fun duplicateBlock(path: BlockPath, index: Int) =
        attempt({ BlockTreeOps.duplicateBlock(current.project, path, index) }) { commit(it.first, "已复制积木") }

    fun deleteBlock(path: BlockPath, index: Int) =
        attempt({ BlockTreeOps.deleteBlock(current.project, path, index) }) { commit(it, "已删除积木") }

    fun moveBlock(path: BlockPath, index: Int, delta: Int) =
        attempt({ BlockTreeOps.moveBlock(current.project, path, index, delta) }) { commit(it) }

    fun updateBlockParams(path: BlockPath, index: Int, params: Map<String, JsonElement>) =
        attempt({ BlockTreeOps.updateParams(current.project, path, index, params) }) { commit(it) }

    // --- undo（AI 改写）
    fun undo() {
        val previous = current.undoProject ?: return
        commit(previous, "已恢复改写前的项目", undoProject = null)
    }

    fun dismissUndo() = _state.update { it.copy(undoProject = null) }
}
