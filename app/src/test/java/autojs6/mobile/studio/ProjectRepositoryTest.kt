package autojs6.mobile.studio

import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectLibraryState
import autojs6.mobile.studio.core.store.ProjectRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun named(name: String): ProjectLibraryState {
        val initial = ProjectLibraryOps.createInitial()
        return ProjectLibraryOps.rename(initial, initial.activeProjectId, name)
    }

    private fun ProjectLibraryState.activeName() = ProjectLibraryOps.activeProject(this).name

    @Test
    fun saveThenLoadRoundTrips() {
        val dir = tmp.newFolder()
        assertTrue(ProjectRepository(dir).save(named("A")).isSuccess)
        val loaded = ProjectRepository(dir).load()
        assertNull(loaded.error)
        assertEquals("A", loaded.state.activeName())
        assertFalse(File(dir, "projects.tmp").exists())
    }

    @Test
    fun corruptPrimaryRestoresFromBackupAndIsQuarantined() {
        val dir = tmp.newFolder()
        val repo = ProjectRepository(dir)
        repo.save(named("A")).getOrThrow()
        repo.save(named("B")).getOrThrow()
        File(dir, "projects.json").writeText("{ broken")

        val loaded = repo.load()
        assertTrue(loaded.restoredFromBackup)
        assertEquals("A", loaded.state.activeName())
        assertNotNull(loaded.quarantinedFile)
        assertEquals("{ broken", File(loaded.quarantinedFile!!).readText())
    }

    @Test
    fun corruptPrimaryNeverOverwritesGoodBackup() {
        val dir = tmp.newFolder()
        val repo = ProjectRepository(dir)
        repo.save(named("A")).getOrThrow()
        repo.save(named("B")).getOrThrow()
        File(dir, "projects.json").writeText("garbage")
        repo.save(named("C")).getOrThrow()

        File(dir, "projects.json").writeText("garbage")
        assertEquals("A", repo.load().state.activeName())
    }

    @Test
    fun invalidStateIsRejectedAndPrimaryUntouched() {
        val dir = tmp.newFolder()
        val repo = ProjectRepository(dir)
        repo.save(named("A")).getOrThrow()
        val invalid = named("X").copy(activeProjectId = "missing")
        assertTrue(repo.save(invalid).isFailure)
        assertEquals("A", repo.load().state.activeName())
    }

    @Test
    fun interruptedSaveWithoutPrimaryIsRecoveredFromTemp() {
        val dir = tmp.newFolder()
        val repo = ProjectRepository(dir)
        repo.save(named("A")).getOrThrow()
        val primary = File(dir, "projects.json")
        primary.renameTo(File(dir, "projects.tmp"))

        val loaded = repo.load()
        assertNull(loaded.error)
        assertEquals("A", loaded.state.activeName())
        assertTrue(primary.exists())
    }

    @Test
    fun staleCorruptTempIsDiscarded() {
        val dir = tmp.newFolder()
        val repo = ProjectRepository(dir)
        repo.save(named("A")).getOrThrow()
        File(dir, "projects.tmp").writeText("half-written")
        assertEquals("A", repo.load().state.activeName())
        assertFalse(File(dir, "projects.tmp").exists())
    }

    @Test
    fun restoreBackupWritesBackToPrimary() {
        val dir = tmp.newFolder()
        val repo = ProjectRepository(dir)
        repo.save(named("A")).getOrThrow()
        repo.save(named("B")).getOrThrow()
        val restored = repo.restoreBackup()
        assertNull(restored.error)
        assertEquals("A", ProjectRepository(dir).load().state.activeName())
    }
}
