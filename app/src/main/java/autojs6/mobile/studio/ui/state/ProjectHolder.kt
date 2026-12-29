package autojs6.mobile.studio.ui.state

import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.fix.QuickFix
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.ProjectTemplates
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectLibraryState
import autojs6.mobile.studio.core.store.ProjectSnapshot
import autojs6.mobile.studio.core.record.RecordResult
import autojs6.mobile.studio.core.record.RecorderConverter
import autojs6.mobile.studio.native.accessibility.StudioAccessibilityService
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
    val lineBlocks: List<String?> = emptyList(),
    val diagnostics: List<Diagnostic>,
    /** 仅用于“AI 刚改写过”的提示条；通用撤销请用 [ProjectHolder.canUndo]。 */
    val undoProject: Project? = null,
    val hasBackup: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val copiedBlocks: List<Block> = emptyList(),
    /** 选中的积木 id：AI 改写只允许修改该积木子树。 */
    val focusBlockId: String? = null,
    /** 操作录制是否进行中。 */
    val recording: Boolean = false,
    /** 已录制事件数（录制中展示）。 */
    val recordedCount: Int = 0,
    /** 最近一次录制转换结果摘要。 */
    val lastRecording: RecordResult? = null,
)

class ProjectHolder(
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val feedback: FeedbackHolder,
    private val plugins: () -> DevicePlugins,
) {
    private val undoStack = ArrayDeque<Project>()
    private val redoStack = ArrayDeque<Project>()
    private var lastCoalesceKey: String? = null
    private var lastCoalesceAt: Long = 0L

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
        base: ProjectUiState? = null,
    ): ProjectUiState {
        val generated = CodeGen.generate(project)
        val focus = base?.focusBlockId?.takeIf { id -> BlockTreeOps.findById(project, id) != null }
        return ProjectUiState(
            library = library,
            project = project,
            code = generated.code,
            lineBlocks = generated.lineBlocks,
            diagnostics = Diagnose.diagnose(generated.code, plugins),
            undoProject = base?.undoProject,
            hasBackup = base?.hasBackup ?: false,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            copiedBlocks = base?.copiedBlocks ?: emptyList(),
            focusBlockId = focus,
            recording = base?.recording ?: false,
            recordedCount = base?.recordedCount ?: 0,
            lastRecording = base?.lastRecording,
        )
    }

    suspend fun load() {
        val result = withContext(Dispatchers.IO) { container.projectRepository.load() }
        undoStack.clear()
        redoStack.clear()
        lastCoalesceKey = null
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
        undoStack.clear()
        redoStack.clear()
        lastCoalesceKey = null
        _state.update { derive(library, plugins(), base = it.copy(undoProject = null, focusBlockId = null)) }
        feedback.notice(notice)
        persist()
    }

    private fun pushUndo(project: Project) {
        undoStack.addLast(project)
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
    }

    /**
     * 提交单个项目修改。默认记录到撤销栈并按时间间隔记快照；
     * [coalesceKey] 相同的连续编辑（如拖动数值）在 1.5 秒内合并为一步撤销。
     */
    fun commit(
        project: Project,
        notice: String? = null,
        undoProject: Project? = null,
        coalesceKey: String? = null,
        recordUndo: Boolean = true,
    ) {
        val before = current.project
        if (project == before) {
            if (notice != null) feedback.notice(notice)
            return
        }
        val now = System.currentTimeMillis()
        if (recordUndo) {
            val coalesce = coalesceKey != null && coalesceKey == lastCoalesceKey && now - lastCoalesceAt < 1500L
            if (!coalesce) pushUndo(before)
            lastCoalesceKey = coalesceKey
            lastCoalesceAt = now
            redoStack.clear()
        }
        _state.update {
            val withSnapshot = ProjectLibraryOps.recordSnapshot(it.library, it.project, now)
            val library = ProjectLibraryOps.updateProject(withSnapshot, project)
            derive(library, plugins(), project, base = it.copy(undoProject = undoProject))
        }
        if (notice != null) feedback.notice(notice)
        persist()
    }

    private inline fun <T> attempt(block: () -> T, onSuccess: (T) -> Unit) {
        runCatching(block).onSuccess(onSuccess).onFailure(feedback::report)
    }

    // --- library
    fun newProject(kind: NewProjectKind, name: String?) {
        attempt({ ProjectLibraryOps.createProject(current.library, kind, name) }) { (library, project) ->
            applyLibrary(library, "已创建新项目：${project.name}")
        }
    }

    fun createFromTemplate(template: ProjectTemplates.Template) {
        attempt({ ProjectLibraryOps.addProject(current.library, template.project, template.title) }) { (library, project) ->
            applyLibrary(library, "已从模板新建：${project.name}")
        }
    }

    fun importProjectJson(text: String) {
        try {
            val imported = container.projectRepository.parseImportedProject(text)
            val (library, project) = ProjectLibraryOps.addProject(current.library, imported)
            applyLibrary(library, "已导入项目：${project.name}")
        } catch (error: Exception) {
            feedback.report(error)
        }
    }

    fun switch(id: String) = attempt({ ProjectLibraryOps.switchActive(current.library, id) }) { applyLibrary(it, "已切换项目") }
    fun rename(id: String, name: String) = attempt({ ProjectLibraryOps.rename(current.library, id, name) }) { applyLibrary(it, "项目已重命名") }
    fun duplicate(id: String) = attempt({ ProjectLibraryOps.duplicate(current.library, id) }) { applyLibrary(it.first, "已复制项目") }
    fun delete(id: String) = attempt({ ProjectLibraryOps.delete(current.library, id) }) { applyLibrary(it, "项目已删除") }

    fun restoreSnapshot(projectId: String, snapshot: ProjectSnapshot) {
        attempt({
            val (library, restored) = ProjectLibraryOps.restoreSnapshot(current.library, projectId, snapshot)
            val active = ProjectLibraryOps.switchActive(library, projectId)
            ProjectLibraryOps.updateProject(active, restored)
        }) { applyLibrary(it, "已恢复历史版本") }
    }

    fun restoreBackup() {
        scope.launch {
            val result = withContext(Dispatchers.IO) { container.projectRepository.restoreBackup() }
            undoStack.clear()
            redoStack.clear()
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
    // --- 操作录制
    fun startRecording() {
        val service = StudioAccessibilityService.instance
        if (service == null) {
            feedback.error("无障碍服务未启用，无法录制。请先在系统设置中启用无障碍控件服务。")
            return
        }
        service.startRecording()
        _state.update { it.copy(recording = true, recordedCount = 0, lastRecording = null) }
        scope.launch {
            while (_state.value.recording) {
                kotlinx.coroutines.delay(800)
                _state.update { it.copy(recordedCount = service.recordedCount()) }
            }
        }
    }

    fun stopRecording() {
        val service = StudioAccessibilityService.instance
        val events = service?.stopRecording().orEmpty()
        val result = RecorderConverter.convert(events)
        _state.update { it.copy(recording = false, recordedCount = events.size, lastRecording = result) }
        if (result.blocks.isEmpty()) {
            feedback.error("录制结束：没有可转换的操作（跳过 ${result.skipped} 个事件）。")
            return
        }
        attempt({ BlockTreeOps.insertBlocks(current.project, BlockPath(), null, result.blocks) }) {
            commit(it, "录制完成：已追加 ${result.total} 个积木（跳过 ${result.skipped} 个事件）")
        }
    }

    fun undoLastRecording() {
        if (!canUndo()) {
            feedback.error("没有可撤销的录制。")
            return
        }
        undo()
        _state.update { it.copy(lastRecording = null) }
    }

    private fun canUndo(): Boolean = undoStack.isNotEmpty()

    fun cancelRecording() {
        StudioAccessibilityService.instance?.stopRecording()
        _state.update { it.copy(recording = false, recordedCount = 0) }
        feedback.notice("已取消录制，本次操作不会写入项目。")
    }

    fun addBlock(path: BlockPath, type: BlockType, atIndex: Int?) =
        attempt({ BlockTreeOps.addBlock(current.project, path, type, atIndex) }) { commit(it.first, "已添加 ${type.wireName}") }

    fun duplicateBlock(path: BlockPath, index: Int) =
        attempt({ BlockTreeOps.duplicateBlock(current.project, path, index) }) { commit(it.first, "已复制积木") }

    fun deleteBlock(path: BlockPath, index: Int) =
        attempt({ BlockTreeOps.deleteBlock(current.project, path, index) }) { commit(it, "已删除积木") }

    fun moveBlock(path: BlockPath, index: Int, delta: Int) =
        attempt({ BlockTreeOps.moveBlock(current.project, path, index, delta) }) { commit(it) }

    fun moveBlockTo(path: BlockPath, fromIndex: Int, toIndex: Int) =
        attempt({ BlockTreeOps.moveBlockTo(current.project, path, fromIndex, toIndex) }) {
            commit(it, "已调整积木顺序")
        }

    fun copyBlock(path: BlockPath, index: Int) = attempt({ BlockTreeOps.getBlocks(current.project, path)[index] }) { block ->
        _state.update { it.copy(copiedBlocks = listOf(block)) }
        feedback.notice("已复制积木，可在任意槽位粘贴")
    }

    fun cutBlock(path: BlockPath, index: Int) = attempt({ BlockTreeOps.removeBlock(current.project, path, index) }) { (next, removed) ->
        _state.update { it.copy(copiedBlocks = listOf(removed)) }
        commit(next, "已剪切积木")
    }

    fun pasteBlocks(path: BlockPath, atIndex: Int? = null) {
        val source = current.copiedBlocks
        if (source.isEmpty()) {
            feedback.notice("剪贴板里还没有积木")
            return
        }
        attempt({ BlockTreeOps.insertBlocks(current.project, path, atIndex, source) }) {
            commit(it, "已粘贴 ${source.size} 个积木")
        }
    }

    fun updateBlockParams(path: BlockPath, index: Int, params: Map<String, JsonElement>) =
        attempt({ BlockTreeOps.updateParams(current.project, path, index, params) }) {
            commit(it, coalesceKey = "params:${path.label()}:$index")
        }

    fun applyQuickFix(diagnostic: Diagnostic) {
        attempt({ QuickFix.apply(current.project, diagnostic, current.lineBlocks).getOrThrow() }) {
            commit(it, "已应用一键修复")
        }
    }

    fun setAiFocus(blockId: String?) {
        _state.update { state ->
            val target = blockId?.takeIf { id -> BlockTreeOps.findById(state.project, id) != null }
            state.copy(focusBlockId = target)
        }
    }

    // --- undo / redo
    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(current.project)
        lastCoalesceKey = null
        _state.update {
            val library = ProjectLibraryOps.updateProject(it.library, previous)
            derive(library, plugins(), previous, base = it.copy(undoProject = null))
        }
        feedback.notice("已撤销")
        persist()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        pushUndo(current.project)
        lastCoalesceKey = null
        _state.update {
            val library = ProjectLibraryOps.updateProject(it.library, next)
            derive(library, plugins(), next, base = it.copy(undoProject = null))
        }
        feedback.notice("已重做")
        persist()
    }

    fun dismissUndo() = _state.update { it.copy(undoProject = null) }

    private companion object {
        const val MAX_UNDO = 20
    }
}
