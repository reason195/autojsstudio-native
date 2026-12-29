package autojs6.mobile.studio.core.store

import autojs6.mobile.studio.core.model.PROJECT_SCHEMA_VERSION
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.SampleProject
import autojs6.mobile.studio.core.model.newBlankProject
import kotlinx.serialization.Serializable

@Serializable
data class ProjectSnapshot(
    val at: Long,
    val project: Project,
)

@Serializable
data class ProjectLibraryState(
    val schemaVersion: Int = PROJECT_SCHEMA_VERSION,
    val activeProjectId: String,
    val projects: List<Project>,
    /** Per-project automatic snapshots (newest last), capped by [ProjectLibraryOps.MAX_SNAPSHOTS]. */
    val snapshots: Map<String, List<ProjectSnapshot>> = emptyMap(),
)

enum class NewProjectKind { BLANK, SAMPLE }

object ProjectLibraryOps {

    fun createInitial(): ProjectLibraryState {
        val initial = SampleProject.fresh("checkin-flow", SampleProject.project.name)
        return ProjectLibraryState(
            schemaVersion = PROJECT_SCHEMA_VERSION,
            activeProjectId = initial.id,
            projects = listOf(initial),
        )
    }

    fun activeProject(state: ProjectLibraryState): Project =
        state.projects.firstOrNull { it.id == state.activeProjectId }
            ?: state.projects.firstOrNull()
            ?: SampleProject.project

    private fun uniqueId(base: String, existing: Set<String>): String {
        val sanitized = base.trim()
            .replace(Regex("[^A-Za-z0-9_-]+"), "-")
            .trim('-')
            .take(48)
            .ifEmpty { "project" }
        if (sanitized !in existing) return sanitized
        var counter = 2
        while ("$sanitized-$counter" in existing) counter += 1
        return "$sanitized-$counter".take(60)
    }

    private fun uniqueName(base: String, existing: Set<String>): String {
        val trimmed = base.trim().take(80).ifEmpty { "未命名项目" }
        if (trimmed !in existing) return trimmed
        var counter = 2
        while ("$trimmed ($counter)" in existing) counter += 1
        return "$trimmed ($counter)".take(80)
    }

    fun createProject(
        state: ProjectLibraryState,
        kind: NewProjectKind,
        name: String? = null,
    ): Pair<ProjectLibraryState, Project> {
        val existingIds = state.projects.map { it.id }.toSet()
        val existingNames = state.projects.map { it.name }.toSet()
        val desiredName = name?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (kind == NewProjectKind.SAMPLE) SampleProject.project.name else "空白自动化项目"
        val projectName = uniqueName(desiredName, existingNames)
        val id = uniqueId(if (kind == NewProjectKind.SAMPLE) "checkin-flow" else "flow", existingIds)
        val project = if (kind == NewProjectKind.SAMPLE) {
            SampleProject.fresh(id, projectName)
        } else {
            newBlankProject(id, projectName)
        }
        return ProjectLibraryState(
            activeProjectId = project.id,
            projects = listOf(project) + state.projects,
            snapshots = state.snapshots,
        ) to project
    }

    fun switchActive(state: ProjectLibraryState, projectId: String): ProjectLibraryState {
        require(state.projects.any { it.id == projectId }) { "未找到要切换的项目。" }
        return state.copy(activeProjectId = projectId)
    }

    fun rename(state: ProjectLibraryState, projectId: String, nextName: String): ProjectLibraryState {
        val name = nextName.trim()
        require(name.isNotEmpty()) { "项目名称不能为空。" }
        require(name.length <= 80) { "项目名称不能超过 80 个字符。" }
        require(state.projects.any { it.id == projectId }) { "未找到要重命名的项目。" }
        return state.copy(
            projects = state.projects.map { if (it.id == projectId) it.copy(name = name) else it },
        )
    }

    fun duplicate(state: ProjectLibraryState, projectId: String): Pair<ProjectLibraryState, Project> {
        val source = state.projects.firstOrNull { it.id == projectId }
            ?: throw IllegalArgumentException("未找到要复制的项目。")
        val existingIds = state.projects.map { it.id }.toSet()
        val existingNames = state.projects.map { it.name }.toSet()
        val copy = source.copy(
            id = uniqueId("${source.id}-copy", existingIds),
            name = uniqueName("${source.name} 副本", existingNames),
        )
        return state.copy(
            activeProjectId = copy.id,
            projects = listOf(copy) + state.projects,
        ) to copy
    }

    fun delete(state: ProjectLibraryState, projectId: String): ProjectLibraryState {
        val remaining = state.projects.filterNot { it.id == projectId }
        if (remaining.isEmpty()) return createInitial()
        val active = if (state.activeProjectId == projectId) remaining.first().id else state.activeProjectId
        return state.copy(
            activeProjectId = active,
            projects = remaining,
            snapshots = state.snapshots - projectId,
        )
    }

    const val MAX_SNAPSHOTS = 5
    const val SNAPSHOT_INTERVAL_MS = 60_000L

    /** Adds [project] as a new active entry, assigning a unique id and name when needed. */
    fun addProject(
        state: ProjectLibraryState,
        project: Project,
        desiredName: String? = null,
    ): Pair<ProjectLibraryState, Project> {
        val existingIds = state.projects.map { it.id }.toSet()
        val existingNames = state.projects.map { it.name }.toSet()
        val id = uniqueId(project.id.ifBlank { "project" }, existingIds)
        val name = uniqueName(desiredName?.trim()?.takeIf { it.isNotEmpty() } ?: project.name, existingNames)
        val added = project.copy(id = id, name = name)
        return ProjectLibraryState(
            activeProjectId = added.id,
            projects = listOf(added) + state.projects,
            snapshots = state.snapshots,
        ) to added
    }

    fun snapshotsFor(state: ProjectLibraryState, projectId: String): List<ProjectSnapshot> =
        state.snapshots[projectId].orEmpty()

    /**
     * Records a snapshot of [project] when the last one is older than [minIntervalMs].
     * Keeps at most [limit] snapshots per project so the library file stays small.
     */
    fun recordSnapshot(
        state: ProjectLibraryState,
        project: Project,
        now: Long,
        limit: Int = MAX_SNAPSHOTS,
        minIntervalMs: Long = SNAPSHOT_INTERVAL_MS,
    ): ProjectLibraryState {
        if (limit <= 0) return state
        val existing = state.snapshots[project.id].orEmpty()
        if (existing.isNotEmpty() && now - existing.last().at < minIntervalMs) return state
        if (existing.isNotEmpty() && existing.last().project == project) return state
        val next = (existing + ProjectSnapshot(now, project)).takeLast(limit)
        return state.copy(snapshots = state.snapshots + (project.id to next))
    }

    fun restoreSnapshot(
        state: ProjectLibraryState,
        projectId: String,
        snapshot: ProjectSnapshot,
    ): Pair<ProjectLibraryState, Project> {
        require(state.projects.any { it.id == projectId }) { "未找到要恢复的项目。" }
        val restored = snapshot.project.copy(
            id = projectId,
            name = state.projects.first { it.id == projectId }.name,
        )
        return state to restored
    }

    fun updateProject(state: ProjectLibraryState, project: Project): ProjectLibraryState {
        require(state.projects.any { it.id == project.id }) { "未找到要更新的项目。" }
        return state.copy(
            projects = state.projects.map { if (it.id == project.id) project else it },
        )
    }
}
