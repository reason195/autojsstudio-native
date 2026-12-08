package autojs6.mobile.studio.core.store

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Atomic-ish JSON storage for the project library with a last-known-good
 * backup. Keeps all project data on-device; no server sync.
 */
class ProjectRepository(context: Context) {

    private val directory: File = File(context.filesDir, "studio").apply { mkdirs() }
    private val primaryFile = File(directory, "projects.json")
    private val backupFile = File(directory, "projects.backup.json")

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    data class LoadResult(
        val state: ProjectLibraryState,
        val error: String? = null,
        val restoredFromBackup: Boolean = false,
        val hasBackup: Boolean = false,
    )

    fun load(): LoadResult {
        if (!primaryFile.exists() && !backupFile.exists()) {
            return LoadResult(ProjectLibraryOps.createInitial())
        }
        val primary = runCatching { readState(primaryFile) }
        if (primary.isSuccess) {
            return LoadResult(primary.getOrThrow(), hasBackup = backupFile.exists())
        }

        val backup = runCatching { readState(backupFile) }
        if (backup.isSuccess) {
            return LoadResult(
                state = backup.getOrThrow(),
                error = "主项目库损坏，已从最近一次备份恢复。请检查项目内容后再继续编辑。",
                restoredFromBackup = true,
                hasBackup = true,
            )
        }

        val detail = primary.exceptionOrNull()?.message ?: "未知错误"
        return LoadResult(
            state = ProjectLibraryOps.createInitial(),
            error = "项目库无法读取（$detail），已载入安全的初始示例。原文件未删除，可尝试从备份恢复。",
            hasBackup = backupFile.exists(),
        )
    }

    fun restoreBackup(): LoadResult {
        val backup = runCatching { readState(backupFile) }
        return if (backup.isSuccess) {
            save(backup.getOrThrow())
            LoadResult(backup.getOrThrow(), restoredFromBackup = true, hasBackup = true)
        } else {
            LoadResult(
                state = ProjectLibraryOps.createInitial(),
                error = "备份不可用：${backup.exceptionOrNull()?.message ?: "文件不存在"}",
                hasBackup = backupFile.exists(),
            )
        }
    }

    @Synchronized
    fun save(state: ProjectLibraryState): Result<Unit> = runCatching {
        require(state.projects.isNotEmpty()) { "项目库不能为空。" }
        require(state.projects.any { it.id == state.activeProjectId }) { "当前项目 ID 不在项目库中。" }
        require(state.schemaVersion == autojs6.mobile.studio.core.model.PROJECT_SCHEMA_VERSION) {
            "不支持的项目库 schemaVersion：${state.schemaVersion}"
        }

        val payload = json.encodeToString(ProjectLibraryState.serializer(), state)
        val temp = File(directory, "projects.tmp")
        temp.writeText(payload, Charsets.UTF_8)

        if (primaryFile.exists()) {
            runCatching {
                backupFile.delete()
                primaryFile.copyTo(backupFile, overwrite = true)
            }
        }
        if (primaryFile.exists() && !primaryFile.delete()) {
            throw IllegalStateException("无法替换旧项目库文件。")
        }
        if (!temp.renameTo(primaryFile)) {
            throw IllegalStateException("无法提交项目库文件。")
        }
    }

    fun exportProjectJson(state: ProjectLibraryState): String =
        json.encodeToString(ProjectLibraryState.serializer(), state)

    private fun readState(file: File): ProjectLibraryState {
        if (!file.exists()) throw IllegalStateException("文件不存在")
        val text = file.readText(Charsets.UTF_8)
        if (text.isBlank()) throw IllegalStateException("文件为空")
        val state = json.decodeFromString(ProjectLibraryState.serializer(), text)
        require(state.schemaVersion == autojs6.mobile.studio.core.model.PROJECT_SCHEMA_VERSION) {
            "不支持的 schemaVersion ${state.schemaVersion}"
        }
        require(state.projects.isNotEmpty()) { "项目列表为空" }
        require(state.projects.any { it.id == state.activeProjectId }) { "activeProjectId 无效" }
        require(state.projects.map { it.id }.toSet().size == state.projects.size) { "项目 ID 重复" }
        return state
    }
}
