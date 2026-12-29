package autojs6.mobile.studio

import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.jsonText
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectRepository
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImprovementLibraryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test
    fun addProjectMakesIdsAndNamesUnique() {
        val initial = ProjectLibraryOps.createInitial()
        val existing = ProjectLibraryOps.activeProject(initial)
        val (once, first) = ProjectLibraryOps.addProject(initial, existing)
        assertNotEquals(existing.id, first.id)
        assertNotEquals(existing.name, first.name)
        assertEquals(first.id, once.activeProjectId)

        val (twice, second) = ProjectLibraryOps.addProject(once, existing)
        assertEquals(3, twice.projects.size)
        assertEquals(3, twice.projects.map { it.id }.toSet().size)
        assertEquals(3, twice.projects.map { it.name }.toSet().size)
        assertEquals(second.id, twice.activeProjectId)
    }

    @Test
    fun snapshotsRespectIntervalLimitAndRestore() {
        val initial = ProjectLibraryOps.createInitial()
        val active = ProjectLibraryOps.activeProject(initial)
        val v1 = active.copy(name = "v1")
        val afterFirst = ProjectLibraryOps.recordSnapshot(initial, v1, now = 100_000L)
        assertEquals(1, ProjectLibraryOps.snapshotsFor(afterFirst, active.id).size)

        val tooSoon = ProjectLibraryOps.recordSnapshot(afterFirst, active.copy(name = "v1b"), now = 130_000L)
        assertEquals(1, ProjectLibraryOps.snapshotsFor(tooSoon, active.id).size)

        var state = afterFirst
        for (i in 2..7) {
            state = ProjectLibraryOps.recordSnapshot(
                state,
                active.copy(name = "v$i", root = listOf(Block("b$i", BlockType.SLEEP))),
                now = 100_000L + i * ProjectLibraryOps.SNAPSHOT_INTERVAL_MS,
            )
        }
        val snapshots = ProjectLibraryOps.snapshotsFor(state, active.id)
        assertEquals(ProjectLibraryOps.MAX_SNAPSHOTS, snapshots.size)
        assertEquals("v7", snapshots.last().project.name)

        val target = snapshots.first { it.project.name == "v5" }
        val (restoredLibrary, restored) = ProjectLibraryOps.restoreSnapshot(state, active.id, target)
        assertEquals(active.id, restored.id)
        assertEquals(active.name, restored.name)
        assertEquals("b5", restored.root.first().id)
        assertEquals(1, restored.root.size)
        assertEquals(active.id, restoredLibrary.activeProjectId)
    }

    @Test
    fun deletingProjectRemovesItsSnapshots() {
        val initial = ProjectLibraryOps.createInitial()
        val id = initial.activeProjectId
        val withSnapshot = ProjectLibraryOps.recordSnapshot(
            initial,
            ProjectLibraryOps.activeProject(initial).copy(name = "old"),
            now = 100_000L,
        )
        val deleted = ProjectLibraryOps.delete(withSnapshot, id)
        assertTrue(ProjectLibraryOps.snapshotsFor(deleted, id).isEmpty())
    }

    @Test
    fun importParsingValidatesAndTrimsProject() {
        val dir = tmp.newFolder()
        val repo = ProjectRepository(dir)
        val source = Project(
            id = "imported-flow",
            name = "  我的导入  ",
            root = listOf(Block("a", BlockType.SLEEP, params = mapOf("code" to jsonText("x")))),
        )
        val parsed = repo.parseImportedProject(json.encodeToString(Project.serializer(), source))
        assertEquals("我的导入", parsed.name)
        assertEquals("imported-flow", parsed.id)
        assertEquals(1, BlockTreeOps.countProjectBlocks(parsed))

        assertTrue(runCatching { repo.parseImportedProject("   ") }.isFailure)
        assertTrue(runCatching { repo.parseImportedProject("{ broken") }.isFailure)

        val duplicate = Project(
            id = "dup",
            name = "dup",
            root = listOf(Block("same", BlockType.SLEEP), Block("same", BlockType.BACK)),
        )
        val duplicateJson = json.encodeToString(Project.serializer(), duplicate)
        assertTrue(runCatching { repo.parseImportedProject(duplicateJson) }.isFailure)

        val tooMany = Project(
            id = "many",
            name = "many",
            root = List(5001) { Block("b$it", BlockType.SLEEP) },
        )
        val tooManyJson = json.encodeToString(Project.serializer(), tooMany)
        assertTrue(runCatching { repo.parseImportedProject(tooManyJson) }.isFailure)
    }

}
