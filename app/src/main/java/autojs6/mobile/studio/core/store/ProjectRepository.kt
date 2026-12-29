package autojs6.mobile.studio.core.store

import android.content.Context
import autojs6.mobile.studio.core.model.PROJECT_SCHEMA_VERSION
import autojs6.mobile.studio.core.model.Project
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

/**
 * Durable JSON storage for the project library with a last-known-good backup.
 *
 * Save protocol: write + fsync a temp file, verify it parses, rotate the current
 * primary into the backup only if the primary itself is valid (a corrupt primary
 * never overwrites a good backup), then rename temp over primary. Interrupted
 * saves are recovered on the next [load]. A corrupt primary is copied to
 * [CORRUPT_FILE] before falling back, so the original bytes are never lost.
 * All data stays on-device; no server sync.
 */
class ProjectRepository internal constructor(private val directory: File) {

    constructor(context: Context) : this(File(context.filesDir, DIRECTORY_NAME))

    private val primaryFile = File(directory, PRIMARY_FILE)
    private val backupFile = File(directory, BACKUP_FILE)
    private val tempFile = File(directory, TEMP_FILE)
    private val backupTempFile = File(directory, BACKUP_TEMP_FILE)
    private val corruptFile = File(directory, CORRUPT_FILE)

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    init {
        directory.mkdirs()
    }

    data class LoadResult(
        val state: ProjectLibraryState,
        val error: String? = null,
        val restoredFromBackup: Boolean = false,
        val hasBackup: Boolean = false,
        /** Absolute path of the preserved copy of a corrupt primary file, if one was made. */
        val quarantinedFile: String? = null,
    )

    @Synchronized
    fun load(): LoadResult {
        recoverInterruptedSave()
        if (!primaryFile.exists() && !backupFile.exists()) {
            return LoadResult(ProjectLibraryOps.createInitial())
        }
        val primary = runCatching { readState(primaryFile) }
        if (primary.isSuccess) {
            return LoadResult(primary.getOrThrow(), hasBackup = backupFile.exists())
        }

        val quarantined = if (primaryFile.exists()) quarantine(primaryFile) else null
        val backup = runCatching { readState(backupFile) }
        if (backup.isSuccess) {
            return LoadResult(
                state = backup.getOrThrow(),
                error = MSG_RESTORED_FROM_BACKUP,
                restoredFromBackup = true,
                hasBackup = true,
                quarantinedFile = quarantined,
            )
        }

        val detail = primary.exceptionOrNull()?.message ?: MSG_UNKNOWN
        return LoadResult(
            state = ProjectLibraryOps.createInitial(),
            error = "项目库无法读取（$detail），已载入安全的初始示例。原文件未删除，可尝试从备份恢复。",
            hasBackup = backupFile.exists(),
            quarantinedFile = quarantined,
        )
    }

    @Synchronized
    fun restoreBackup(): LoadResult {
        val state = runCatching { readState(backupFile) }.getOrElse { error ->
            return LoadResult(
                state = ProjectLibraryOps.createInitial(),
                error = "备份不可用：${error.message ?: MSG_FILE_MISSING}",
                hasBackup = backupFile.exists(),
            )
        }
        val saved = save(state)
        return LoadResult(
            state = state,
            error = saved.exceptionOrNull()?.let { "已载入备份，但写回主项目库失败：${it.message ?: MSG_UNKNOWN}" },
            restoredFromBackup = true,
            hasBackup = true,
        )
    }

    @Synchronized
    fun save(state: ProjectLibraryState): Result<Unit> = runCatching {
        validate(state)
        val payload = json.encodeToString(ProjectLibraryState.serializer(), state)
        writeDurably(tempFile, payload)
        readState(tempFile) // verify what actually hit the disk

        if (primaryFile.exists() && runCatching { readState(primaryFile) }.isSuccess) {
            primaryFile.copyTo(backupTempFile, overwrite = true)
            replace(backupTempFile, backupFile)
        }
        replace(tempFile, primaryFile)
    }

    fun exportProjectJson(state: ProjectLibraryState): String =
        json.encodeToString(ProjectLibraryState.serializer(), state)

    /**
     * Parses an imported project JSON file. Accepts a single Project object.
     * Rejects malformed files, oversized projects and duplicate block ids so a
     * bad import can never corrupt the active library.
     */
    fun parseImportedProject(text: String): Project {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("导入文件为空。")
        if (trimmed.length > 2_000_000) throw IllegalArgumentException("导入文件过大（超过 2 MB）。")
        val project = try {
            json.decodeFromString(Project.serializer(), trimmed)
        } catch (error: Exception) {
            throw IllegalArgumentException("导入文件不是有效的项目 JSON：${error.message ?: "解析失败"}")
        }
        val blocks = autojs6.mobile.studio.core.block.BlockTreeOps.countProjectBlocks(project)
        if (blocks > 5_000) throw IllegalArgumentException("导入项目包含过多积木（$blocks 块）。")
        val uniqueIds = autojs6.mobile.studio.core.block.BlockTreeOps.collectIds(project).size
        if (blocks != uniqueIds) throw IllegalArgumentException("导入项目包含重复或空的积木 ID，无法保证编辑安全。")
        return project.copy(
            id = project.id.ifBlank { "imported" },
            name = project.name.trim().ifBlank { "导入项目" }.take(80),
        )
    }

    // ---- internals ----

    /** Promotes a verified temp file if a crash left no primary/backup, then clears leftovers. */
    private fun recoverInterruptedSave() {
        if (!primaryFile.exists() && tempFile.exists() && runCatching { readState(tempFile) }.isSuccess) {
            tempFile.renameTo(primaryFile)
        }
        if (!backupFile.exists() && backupTempFile.exists() && runCatching { readState(backupTempFile) }.isSuccess) {
            backupTempFile.renameTo(backupFile)
        }
        tempFile.delete()
        backupTempFile.delete()
    }

    private fun quarantine(file: File): String? = runCatching {
        file.copyTo(corruptFile, overwrite = true)
        corruptFile.absolutePath
    }.getOrNull()

    private fun writeDurably(file: File, text: String) {
        FileOutputStream(file).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
    }

    /** rename() replaces atomically on POSIX; fall back to delete+rename where it refuses. */
    private fun replace(source: File, target: File) {
        if (source.renameTo(target)) return
        if (target.exists() && !target.delete()) {
            throw IllegalStateException("无法替换文件 ${target.name}。")
        }
        if (!source.renameTo(target)) {
            throw IllegalStateException("无法提交文件 ${target.name}。")
        }
    }

    private fun validate(state: ProjectLibraryState) {
        require(state.schemaVersion == PROJECT_SCHEMA_VERSION) { "不支持的项目库 schemaVersion：${state.schemaVersion}" }
        require(state.projects.isNotEmpty()) { "项目库不能为空。" }
        require(state.projects.any { it.id == state.activeProjectId }) { "当前项目 ID 不在项目库中。" }
        require(state.projects.map { it.id }.toSet().size == state.projects.size) { "项目 ID 重复。" }
    }

    private fun readState(file: File): ProjectLibraryState {
        if (!file.exists()) throw IllegalStateException(MSG_FILE_MISSING)
        val text = file.readText(Charsets.UTF_8)
        if (text.isBlank()) throw IllegalStateException("文件为空")
        val state = json.decodeFromString(ProjectLibraryState.serializer(), text)
        validate(state)
        return state
    }

    private companion object {
        const val DIRECTORY_NAME = "studio"
        const val PRIMARY_FILE = "projects.json"
        const val BACKUP_FILE = "projects.backup.json"
        const val TEMP_FILE = "projects.tmp"
        const val BACKUP_TEMP_FILE = "projects.backup.tmp"
        const val CORRUPT_FILE = "projects.corrupt.json"
        const val MSG_UNKNOWN = "未知错误"
        const val MSG_FILE_MISSING = "文件不存在"
        const val MSG_RESTORED_FROM_BACKUP = "主项目库损坏，已从最近一次备份恢复。请检查项目内容后再继续编辑。"
    }
}
