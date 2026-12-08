package autojs6.mobile.studio

import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectLibraryState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectLibraryTest {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test
    fun createRenameDuplicateDeleteLifecycle() {
        val initial = ProjectLibraryOps.createInitial()
        val (withBlank, blank) = ProjectLibraryOps.createProject(initial, NewProjectKind.BLANK)
        assertEquals(blank.id, withBlank.activeProjectId)
        assertEquals(2, withBlank.projects.size)

        val renamed = ProjectLibraryOps.rename(withBlank, blank.id, "我的流程")
        assertEquals("我的流程", ProjectLibraryOps.activeProject(renamed).name)

        val (duplicated, copy) = ProjectLibraryOps.duplicate(renamed, blank.id)
        assertNotEquals(blank.id, copy.id)
        assertEquals(copy.id, duplicated.activeProjectId)

        val deleted = ProjectLibraryOps.delete(duplicated, copy.id)
        assertTrue(deleted.projects.none { it.id == copy.id })
        assertTrue(deleted.activeProjectId != copy.id)
    }

    @Test
    fun deletingLastProjectFallsBackToInitialLibrary() {
        val state = ProjectLibraryOps.createInitial()
        val after = ProjectLibraryOps.delete(state, state.activeProjectId)
        assertEquals(1, after.projects.size)
        assertEquals(after.projects.first().id, after.activeProjectId)
    }

    @Test
    fun libraryRoundTripsThroughJson() {
        val initial = ProjectLibraryOps.createInitial()
        val (library, _) = ProjectLibraryOps.createProject(initial, NewProjectKind.SAMPLE, "示例副本")
        val encoded = json.encodeToString(ProjectLibraryState.serializer(), library)
        val decoded = json.decodeFromString(ProjectLibraryState.serializer(), encoded)

        assertEquals(library.activeProjectId, decoded.activeProjectId)
        assertEquals(library.projects.size, decoded.projects.size)
        assertEquals(
            ProjectLibraryOps.activeProject(library).root.size,
            ProjectLibraryOps.activeProject(decoded).root.size,
        )
    }
}
